package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.*;
import com.bapidigital.repository.OrderRepository;
import com.bapidigital.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class OrderService {

    /** Allowed status changes. Delivery and pickup orders share the early steps. */
    public static final Map<String, Set<String>> NEXT = Map.of(
            "PENDING_PAYMENT", Set.of("PLACED", "CANCELLED"),
            "PLACED", Set.of("CONFIRMED", "CANCELLED"),
            "CONFIRMED", Set.of("PACKED", "CANCELLED"),
            "PACKED", Set.of("SHIPPED", "READY_FOR_PICKUP", "CANCELLED"),
            "SHIPPED", Set.of("OUT_FOR_DELIVERY", "DELIVERED", "RETURNED_TO_STORE"),
            "OUT_FOR_DELIVERY", Set.of("DELIVERED", "RETURNED_TO_STORE"),
            // The courier could not deliver it: send it again, or cancel (which returns the stock and any money)
            "RETURNED_TO_STORE", Set.of("SHIPPED", "CANCELLED"),
            "READY_FOR_PICKUP", Set.of("PICKED_UP", "CANCELLED"));
    /** A customer may cancel before the order is packed. */
    private static final Set<String> CUSTOMER_CANCELLABLE = Set.of("PENDING_PAYMENT", "PLACED", "CONFIRMED");

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private final OrderRepository orders;
    private final ProductRepository products;
    private final CustomerService customers;
    private final LegalService legal;
    private final StockService stock;
    private final RazorpayClient razorpay;
    private final AuditService audit;
    private final OrderStore store;
    private final Counters counters;
    private final SecureRandom random = new SecureRandom();
    /** Orders one customer may have waiting without paying; each one holds stock. */
    static final int MAX_UNPAID = 10;

    public OrderService(OrderRepository orders, ProductRepository products, CustomerService customers, LegalService legal,
                        StockService stock, RazorpayClient razorpay, AuditService audit, OrderStore store, Counters counters) {
        this.store = store;
        this.counters = counters;
        this.orders = orders;
        this.products = products;
        this.customers = customers;
        this.legal = legal;
        this.stock = stock;
        this.razorpay = razorpay;
        this.audit = audit;
    }

    public record LineRequest(String productId, int quantity) {}
    /** requestId: the same for a repeated checkout. expectedTotal: what the customer saw. Both may be missing. */
    public record PlaceRequest(List<LineRequest> items, String fulfilment, Customer.Address address,
                               String paymentMethod, String note, boolean acceptTerms, String requestId, Double expectedTotal) {}

    /** Builds priced items from the catalogue; the browser's prices are never trusted. */
    private List<Order.Item> priceItems(List<LineRequest> lines) {
        if (lines == null || lines.isEmpty()) throw new IllegalArgumentException("Your cart is empty");
        if (lines.size() > 50) throw new IllegalArgumentException("Too many items in one order");
        Map<String, Integer> qty = new LinkedHashMap<>();
        for (LineRequest l : lines) {
            if (l == null || l.productId() == null || l.quantity() < 1 || l.quantity() > 20)
                throw new IllegalArgumentException("Each item quantity must be between 1 and 20");
            if (qty.merge(l.productId(), l.quantity(), Integer::sum) > 20)
                throw new IllegalArgumentException("Each item quantity must be between 1 and 20");
        }
        List<Order.Item> items = new ArrayList<>();
        for (var e : qty.entrySet()) {
            Product p = products.findLight(e.getKey())
                    .orElseThrow(() -> new IllegalArgumentException("A product in your cart is no longer available"));
            if (Boolean.TRUE.equals(p.getHidden())) throw new IllegalArgumentException(p.getName() + " is no longer available");
            if (p.getStock() != null && p.getStock() < e.getValue())
                throw new IllegalArgumentException(p.getStock() == 0 ? p.getName() + " is out of stock"
                        : "Only " + p.getStock() + " left of " + p.getName());
            double unit = p.getSalePrice() != null && p.getSalePrice() > 0 && p.getSalePrice() < p.getPrice() ? p.getSalePrice() : p.getPrice();
            Order.Item it = new Order.Item();
            it.setProductId(p.getId());
            it.setName(p.getName());
            it.setHsnCode(p.getHsnCode());
            it.setImage(p.getImages() != null && !p.getImages().isEmpty() && p.getImages().get(0).startsWith("http") ? p.getImages().get(0) : null);
            it.setUnitPrice(unit);
            it.setQuantity(e.getValue());
            it.setLineTotal(round(unit * e.getValue()));
            items.add(it);
        }
        return items;
    }

    static double round(double v) { return Math.round(v * 100) / 100.0; }

    private String newOrderNumber() {
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        for (int i = 0; i < 10; i++) {
            String n = "BD-" + date + "-" + (1000 + random.nextInt(9000));
            if (orders.findByOrderNumber(n).isEmpty()) return n;
        }
        return "BD-" + date + "-" + (100_000 + random.nextInt(900_000));
    }

    void addEvent(Order o, String status, String note, String by) {
        Order.StatusEvent ev = new Order.StatusEvent();
        ev.setStatus(status);
        ev.setNote(note);
        ev.setBy(by);
        o.getHistory().add(ev);
        o.setStatus(status);
        o.setUpdatedAt(LocalDateTime.now());
    }

    public Order place(String customerId, PlaceRequest r) {
        if (!r.acceptTerms()) throw new IllegalArgumentException("Please accept the Terms and the Return Policy to place the order");
        Customer c = customers.get(customerId);
        if (!c.isActive()) throw ApiException.forbidden("Your account is suspended");
        if (c.getDeletionRequestedAt() != null)
            throw new IllegalArgumentException("You withdrew your consent or asked us to close your account. Open My account, Privacy & data, to use it again.");
        String requestId = r.requestId() == null || !r.requestId().matches("[A-Za-z0-9-]{8,64}") ? null : r.requestId();
        if (requestId != null) {
            Optional<Order> earlier = orders.findByCustomerIdAndRequestId(customerId, requestId);
            if (earlier.isPresent()) return earlier.get();
        }
        if (orders.countByCustomerIdAndStatusInAndPaymentStatusIn(customerId, List.of("PENDING_PAYMENT", "PLACED"), List.of("PENDING", "FAILED")) >= MAX_UNPAID)
            throw ApiException.tooMany("You have " + MAX_UNPAID + " orders waiting for payment or confirmation. Please finish or cancel one first.");
        BusinessInfo biz = legal.info();
        String ful = "PICKUP".equals(r.fulfilment()) ? "PICKUP" : "DELIVERY";
        if ("PICKUP".equals(ful) && !biz.isPickupEnabled()) throw new IllegalArgumentException("Store pickup is not available right now");
        String pay = r.paymentMethod() == null ? "" : r.paymentMethod();
        switch (pay) {
            case "ONLINE" -> { if (!biz.isOnlinePaymentEnabled() || !razorpay.configured()) throw new IllegalArgumentException("Online payment is not available right now"); }
            case "COD" -> { if (!biz.isCodEnabled() && !"PICKUP".equals(ful)) throw new IllegalArgumentException("Cash on delivery is not available"); }
            case "WHATSAPP" -> { if (!biz.isWhatsappOrderEnabled()) throw new IllegalArgumentException("WhatsApp ordering is not available"); }
            default -> throw new IllegalArgumentException("Please choose a payment method");
        }
        Order o = new Order();
        o.setItems(priceItems(r.items()));
        o.setFulfilment(ful);
        if ("DELIVERY".equals(ful)) {
            CustomerService.validateAddress(r.address());
            o.setShippingAddress(r.address());
        }
        o.setSubtotal(round(o.getItems().stream().mapToDouble(Order.Item::getLineTotal).sum()));
        double fee = biz.getShippingFee() == null ? 0 : biz.getShippingFee();
        boolean free = "PICKUP".equals(ful) || (biz.getFreeShippingAbove() != null && o.getSubtotal() >= biz.getFreeShippingAbove());
        o.setShippingFee(free ? 0 : fee);
        o.setTotal(round(o.getSubtotal() + o.getShippingFee()));
        if (r.expectedTotal() != null && Math.abs(r.expectedTotal() - o.getTotal()) > 0.005)
            throw ApiException.conflict("The price or delivery fee has changed. The new total is ₹" + money(o.getTotal()) + ". Please check your order and place it again.");
        o.setRequestId(requestId);
        o.setCustomerId(c.getId());
        o.setCustomerName(c.getName());
        o.setCustomerEmail(c.getEmail());
        o.setCustomerPhone(c.getPhone() != null ? c.getPhone() : r.address() != null ? r.address().getPhone() : null);
        o.setPaymentMethod(pay);
        o.setCustomerNote(r.note() == null ? null : r.note().substring(0, Math.min(500, r.note().length())));
        o.setOrderNumber(newOrderNumber());
        stock.reserve(o);
        if ("ONLINE".equals(pay)) {
            addEvent(o, "PENDING_PAYMENT", "Waiting for online payment", "customer");
            try {
                o.setRazorpayOrderId(razorpay.createOrder(o.getTotal(), o.getOrderNumber()));
            } catch (RuntimeException e) {
                stock.release(o);
                log.error("Razorpay order creation failed", e);
                throw new IllegalArgumentException("Could not start the online payment. Please try again or choose another method.");
            }
        } else {
            addEvent(o, "PLACED", "WHATSAPP".equals(pay) ? "Order sent on WhatsApp" : "Pay on " + ("PICKUP".equals(ful) ? "pickup" : "delivery"), "customer");
        }
        try {
            o = insert(o);
        } catch (RuntimeException e) {
            stock.release(o);
            // The same checkout arrived twice at once and the other one was saved first
            Optional<Order> other = requestId == null ? Optional.empty() : orders.findByCustomerIdAndRequestId(customerId, requestId);
            if (e instanceof DuplicateKeyException && other.isPresent()) return other.get();
            throw e;
        }
        audit.info("ORDER_PLACED", o.getOrderNumber(), pay + " " + o.getTotal());
        return o;
    }

    /** A new order number is tried if somebody else got the same one in the same moment. */
    private Order insert(Order o) {
        for (int i = 0; ; i++) {
            try {
                return orders.save(o);
            } catch (DuplicateKeyException e) {
                boolean number = orders.findByOrderNumber(o.getOrderNumber()).isPresent();
                if (!number || i == 5 || (o.getRequestId() != null && orders.findByCustomerIdAndRequestId(o.getCustomerId(), o.getRequestId()).isPresent())) throw e;
                o.setOrderNumber(newOrderNumber());
            }
        }
    }

    static String money(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.2f", v); }

    public Order getForCustomer(String customerId, String orderNumber) {
        Order o = orders.findByOrderNumber(orderNumber).orElseThrow(() -> new NoSuchElementException("Order not found"));
        if (!customerId.equals(o.getCustomerId())) throw new NoSuchElementException("Order not found");
        return o;
    }

    public List<Order> forCustomer(String customerId) {
        return orders.findByCustomerIdOrderByCreatedAtDesc(customerId);
    }

    public Order get(String orderNumber) {
        return orders.findByOrderNumber(orderNumber).orElseThrow(() -> new NoSuchElementException("Order not found"));
    }

    /**
     * Records a payment that Razorpay has confirmed. The browser and the webhook both report it, sometimes twice and
     * sometimes long after a refund, so a payment that is already recorded changes nothing.
     */
    public Order markPaid(String orderNumber, String paymentId, String source) {
        boolean[] first = {false};
        Order o = store.change(orderNumber, x -> {
            first[0] = false;
            if (x.getRazorpayPaymentId() != null) return;
            first[0] = true;
            x.setRazorpayPaymentId(paymentId);
            x.setPaymentStatus("PAID");
            if ("PENDING_PAYMENT".equals(x.getStatus())) addEvent(x, "PLACED", "Payment received (" + source + ")", "system");
        });
        if (!first[0]) {
            if (!paymentId.equals(o.getRazorpayPaymentId()))
                audit.alert("SECOND_PAYMENT_ON_ORDER", orderNumber, "Payment " + paymentId + " needs a manual refund");
            return o;
        }
        audit.info("PAYMENT_CAPTURED", orderNumber, paymentId);
        if (!"CANCELLED".equals(o.getStatus())) return o;
        audit.warn("PAYMENT_ON_CANCELLED_ORDER", orderNumber, "Payment " + paymentId + " is being refunded");
        return refund(orderNumber, o.getTotal(), "Paid after the order was cancelled");
    }

    public Order verifyPayment(String customerId, String orderNumber, String rzpOrderId, String paymentId, String signature) {
        Order o = getForCustomer(customerId, orderNumber);
        if (!Objects.equals(o.getRazorpayOrderId(), rzpOrderId) || !razorpay.verifyPayment(rzpOrderId, paymentId, signature)) {
            audit.alert("PAYMENT_SIGNATURE_INVALID", orderNumber, "Payment " + paymentId);
            throw new IllegalArgumentException("Payment could not be verified. If money was deducted it will be confirmed or refunded automatically.");
        }
        return markPaid(orderNumber, paymentId, "checkout");
    }

    /** Razorpay webhook: confirms payments even if the browser closed early, and records failed payments and refunds. */
    public void webhook(String body, String signature) {
        if (!razorpay.verifyWebhook(body, signature)) {
            audit.alert("WEBHOOK_SIGNATURE_INVALID", null, null);
            throw ApiException.unauthorized("Invalid signature");
        }
        try {
            var root = new tools.jackson.databind.ObjectMapper().readTree(body);
            var pay = root.path("payload").path("payment").path("entity");
            var refund = root.path("payload").path("refund").path("entity");
            switch (root.path("event").asText("")) {
                case "payment.captured", "order.paid" -> orders.findByRazorpayOrderId(pay.path("order_id").asText("")).ifPresent(o -> {
                    if (pay.path("amount").asLong() != Math.round(o.getTotal() * 100) || !"INR".equals(pay.path("currency").asText("INR")))
                        audit.alert("PAYMENT_AMOUNT_MISMATCH", o.getOrderNumber(), "Payment " + pay.path("id").asText("") + " of " + pay.path("amount").asLong() + " paise");
                    else markPaid(o.getOrderNumber(), pay.path("id").asText(""), "webhook");
                });
                case "payment.failed" -> orders.findByRazorpayOrderId(pay.path("order_id").asText(""))
                        .ifPresent(o -> paymentFailed(o.getOrderNumber(), pay.path("error_description").asText("")));
                case "refund.processed", "refund.failed" -> orders.findByRazorpayPaymentId(refund.path("payment_id").asText(""))
                        .ifPresent(o -> refundReported(o.getOrderNumber(), refund.path("id").asText(""), refund.path("amount").asLong() / 100.0,
                                "refund.processed".equals(root.path("event").asText(""))));
                default -> { }
            }
        } catch (tools.jackson.core.JacksonException e) {
            throw new IllegalArgumentException("Bad webhook body");
        }
    }

    private void paymentFailed(String orderNumber, String reason) {
        store.change(orderNumber, o -> {
            if (!"PENDING_PAYMENT".equals(o.getStatus())) return;
            o.setPaymentStatus("FAILED");
            addNote(o, "A payment did not go through" + (reason.isBlank() ? "" : ": " + cut(reason, 150)) + ". You can pay again.");
        });
    }

    /** A refund Razorpay reports: one we started, or one made in the Razorpay dashboard. */
    private void refundReported(String orderNumber, String id, double amount, boolean ok) {
        Order o = store.change(orderNumber, x -> {
            Order.Refund r = x.getRefunds().stream().filter(y -> id.equals(y.getGatewayId())).findFirst()
                    .or(() -> x.getRefunds().stream().filter(y -> y.getGatewayId() == null && Math.abs(y.getAmount() - amount) < 0.005 && !"DONE".equals(y.getStatus())).findFirst())
                    .orElse(null);
            if (r == null) {
                if (!ok) return;
                r = newRefund(x, amount, "Refund made in Razorpay");
                addNote(x, "Refund of ₹" + money(amount) + " made (" + id + ")");
            }
            r.setGatewayId(id);
            r.setStatus(ok ? "DONE" : "FAILED");
            if (!ok) r.setKey(key()); // that refund is finished as far as Razorpay is concerned; a retry is a new one
            settle(x);
        });
        if (!ok) audit.alert("REFUND_FAILED", o.getOrderNumber(), "Razorpay reports refund " + id + " failed. Retry it from the order.");
    }

    public Order cancelByCustomer(String customerId, String orderNumber, String reason) {
        Order o = getForCustomer(customerId, orderNumber);
        if (!CUSTOMER_CANCELLABLE.contains(o.getStatus()))
            throw new IllegalArgumentException("This order can no longer be cancelled. You can request a return after delivery.");
        return cancel(o, reason == null || reason.isBlank() ? "Cancelled by customer" : cut(reason, 300), "customer");
    }

    /** The cancellation is saved first. Only the request that saved it returns the stock and the money. */
    private Order cancel(Order o, String reason, String by) {
        boolean hadStock = o.isStockReserved();
        o.setStockReserved(false);
        o.setCancelReason(cut(reason, 300));
        addEvent(o, "CANCELLED", cut(reason, 300), by);
        o = store.save(o);
        if (hadStock) stock.putBack(o);
        audit.info("ORDER_CANCELLED", o.getOrderNumber(), reason);
        double left = refundable(o);
        return o.getRazorpayPaymentId() == null && !"PAID".equals(o.getPaymentStatus()) || left <= 0 ? o
                : refund(o.getOrderNumber(), left, "Order cancelled");
    }

    /** Customers see "store" instead of staff usernames, which are half of a staff login. For replies only, never saved. */
    public static void hideStaff(List<Order.StatusEvent> history) {
        history.forEach(h -> { if (h.getBy() != null && !Set.of("customer", "system").contains(h.getBy())) h.setBy("store"); });
    }

    // ---------- Refunds ----------

    private static String cut(String s, int n) { return s == null ? null : s.substring(0, Math.min(n, s.length())); }

    private String key() { return new java.math.BigInteger(128, random).toString(36); }

    /** Paid money that is not refunded and not promised to a refund that is under way or must be retried. */
    static double refundable(Order o) {
        double open = o.getRefunds().stream().filter(r -> !"DONE".equals(r.getStatus())).mapToDouble(Order.Refund::getAmount).sum();
        return round(o.getTotal() - o.getRefundedAmount() - open);
    }

    private Order.Refund newRefund(Order o, double amount, String why) {
        Order.Refund r = new Order.Refund();
        r.setKey(key());
        r.setAmount(amount);
        r.setReason(why);
        o.getRefunds().add(r);
        return r;
    }

    /** Works out the amount refunded and the payment status from the list of refunds. */
    static void settle(Order o) {
        double done = round(o.getRefunds().stream().filter(r -> "DONE".equals(r.getStatus())).mapToDouble(Order.Refund::getAmount).sum());
        // Orders refunded before the list existed keep the amount they had
        o.setRefundedAmount(o.getRefunds().isEmpty() ? o.getRefundedAmount() : done);
        boolean open = o.getRefunds().stream().anyMatch(r -> !"DONE".equals(r.getStatus()));
        o.setPaymentStatus(open ? "REFUND_PENDING" : o.getRefundedAmount() >= o.getTotal() - 0.001 ? "REFUNDED"
                : o.getRefundedAmount() > 0 ? "PARTIALLY_REFUNDED" : "PAID");
    }

    /** Refunds through Razorpay for online payments; other methods are marked for a manual refund. */
    public Order refund(String orderNumber, double amount, String why) {
        double sum = round(amount);
        if (sum <= 0) return get(orderNumber);
        boolean[] online = {false};
        String[] ref = {null};
        Order o = store.change(orderNumber, x -> {
            if (sum > refundable(x) + 0.001) throw new IllegalArgumentException("Refund is more than the amount paid");
            if (x.getRefunds().isEmpty() && x.getRefundedAmount() > 0) { // refunded before the list existed
                Order.Refund old = newRefund(x, x.getRefundedAmount(), "Earlier refunds");
                old.setStatus("DONE");
            }
            online[0] = "ONLINE".equals(x.getPaymentMethod()) && x.getRazorpayPaymentId() != null;
            Order.Refund r = newRefund(x, sum, why);
            ref[0] = r.getKey();
            if (!online[0]) {
                r.setStatus("DONE");
                addNote(x, "Refund of ₹" + money(sum) + " to be paid by the store: " + why);
            }
            settle(x);
        });
        audit.info("REFUND", orderNumber, "₹" + money(sum) + " " + why);
        return online[0] ? send(o, ref[0]) : o;
    }

    /** Asks Razorpay for a refund that is already written down, so a failure can be retried and never pays twice. */
    private Order send(Order o, String ref) {
        Order.Refund r = o.getRefunds().stream().filter(x -> ref.equals(x.getKey())).findFirst().orElseThrow();
        String id;
        try {
            id = razorpay.refund(o.getRazorpayPaymentId(), r.getAmount(), ref);
        } catch (RuntimeException e) {
            log.error("Refund for {} failed", o.getOrderNumber(), e);
            audit.alert("REFUND_FAILED", o.getOrderNumber(), "₹" + money(r.getAmount()) + " was not refunded: " + cut(e.getMessage(), 200) + ". Retry it from the order.");
            boolean refused = e instanceof RazorpayClient.Refused;
            return store.change(o.getOrderNumber(), x -> x.getRefunds().stream().filter(y -> ref.equals(y.getKey()) && !"DONE".equals(y.getStatus())).findFirst().ifPresent(y -> {
                y.setStatus("FAILED");
                if (refused) y.setKey(key()); // refused for certain; after a timeout the key stays, so a retry cannot pay twice
                settle(x);
            }));
        }
        return store.change(o.getOrderNumber(), x -> x.getRefunds().stream().filter(y -> ref.equals(y.getKey())).findFirst().ifPresent(y -> {
            y.setGatewayId(id);
            if ("DONE".equals(y.getStatus())) return; // the webhook was faster
            y.setStatus("DONE");
            addNote(x, "Refund of ₹" + money(y.getAmount()) + " started (" + id + "): " + y.getReason());
            settle(x);
        }));
    }

    /** Staff press this when Razorpay refused a refund or did not answer. */
    public Order retryRefunds(String orderNumber) {
        LocalDateTime stuck = LocalDateTime.now().minusMinutes(2);
        Order o = get(orderNumber);
        List<String> open = o.getRefunds().stream().filter(r -> "FAILED".equals(r.getStatus()) || "PENDING".equals(r.getStatus()) && r.getAt().isBefore(stuck))
                .map(Order.Refund::getKey).toList();
        if (open.isEmpty()) throw new IllegalArgumentException("No refund is waiting on this order");
        // Claim them first, so pressing the button twice sends one request
        o.getRefunds().stream().filter(r -> open.contains(r.getKey())).forEach(r -> { r.setStatus("PENDING"); r.setAt(LocalDateTime.now()); });
        o = store.save(o);
        for (String ref : open) o = send(o, ref);
        return o;
    }

    private void addNote(Order o, String note) {
        Order.StatusEvent ev = new Order.StatusEvent();
        ev.setStatus(o.getStatus());
        ev.setNote(note);
        ev.setBy("system");
        o.getHistory().add(ev);
    }

    /** Staff moves an order to its next status, optionally with courier and tracking number. */
    public Order updateStatus(String orderNumber, String status, String note, String courier, String tracking, String by) {
        Order o = get(orderNumber);
        if (!NEXT.getOrDefault(o.getStatus(), Set.of()).contains(status))
            throw new IllegalArgumentException("Cannot change status from " + o.getStatus() + " to " + status);
        if ("PICKUP".equals(o.getFulfilment()) && Set.of("SHIPPED", "OUT_FOR_DELIVERY", "DELIVERED").contains(status))
            throw new IllegalArgumentException("This is a store-pickup order");
        if ("DELIVERY".equals(o.getFulfilment()) && Set.of("READY_FOR_PICKUP", "PICKED_UP").contains(status))
            throw new IllegalArgumentException("This is a delivery order");
        if ("PLACED".equals(status) && "ONLINE".equals(o.getPaymentMethod()) && !"PAID".equals(o.getPaymentStatus()))
            throw new IllegalArgumentException("Payment has not been received for this order");
        note = cut(note, 500);
        if ("CANCELLED".equals(status)) return cancel(o, note == null || note.isBlank() ? "Cancelled by store" : note, by);
        if (courier != null && !courier.isBlank()) o.setCourier(cut(courier.trim(), 60));
        if (tracking != null && !tracking.isBlank()) o.setTrackingNumber(cut(tracking.trim(), 60));
        if (Set.of("DELIVERED", "PICKED_UP").contains(status) && !"ONLINE".equals(o.getPaymentMethod())
                && "PENDING".equals(o.getPaymentStatus())) {
            o.setPaymentStatus("PAID"); // cash / WhatsApp payment collected on handover
        }
        addEvent(o, status, note, by);
        o = store.save(o);
        audit.info("ORDER_STATUS", o.getOrderNumber(), status);
        if (o.getInvoiceNumber() == null) { // only after the save, so a refused change does not use up a number
            o.setInvoiceNumber(counters.nextInvoice(LocalDate.now()));
            o.setInvoiceDate(LocalDateTime.now());
            o = store.save(o);
        }
        return o;
    }

    public org.springframework.data.domain.Page<Order> list(String status, int page, int size) {
        var p = org.springframework.data.domain.PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        return status == null || status.isBlank() ? orders.findAllByOrderByCreatedAtDesc(p) : orders.findByStatusOrderByCreatedAtDesc(status, p);
    }

    /** Unpaid online orders older than 30 minutes are cancelled and their stock released. */
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 600_000, initialDelay = 120_000)
    public void expireUnpaid() {
        for (Order o : orders.findByStatusAndCreatedAtBefore("PENDING_PAYMENT", LocalDateTime.now().minusMinutes(30))) {
            try {
                cancel(o, "Payment not completed in time", "system");
            } catch (RuntimeException e) { // one problem order must not keep the others waiting; it is tried again in 10 minutes
                log.warn("Could not expire order {}: {}", o.getOrderNumber(), e.getMessage());
            }
        }
    }

}
