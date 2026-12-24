package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.*;
import com.bapidigital.repository.OrderRepository;
import com.bapidigital.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
            "SHIPPED", Set.of("OUT_FOR_DELIVERY", "DELIVERED"),
            "OUT_FOR_DELIVERY", Set.of("DELIVERED"),
            "READY_FOR_PICKUP", Set.of("PICKED_UP", "CANCELLED"),
            "DELIVERED", Set.of(),
            "PICKED_UP", Set.of(),
            "CANCELLED", Set.of());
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
    private final SecureRandom random = new SecureRandom();

    public OrderService(OrderRepository orders, ProductRepository products, CustomerService customers, LegalService legal,
                        StockService stock, RazorpayClient razorpay, AuditService audit) {
        this.orders = orders;
        this.products = products;
        this.customers = customers;
        this.legal = legal;
        this.stock = stock;
        this.razorpay = razorpay;
        this.audit = audit;
    }

    public record LineRequest(String productId, int quantity) {}
    public record PlaceRequest(List<LineRequest> items, String fulfilment, Customer.Address address,
                               String paymentMethod, String note, boolean acceptTerms) {}

    /** Builds priced items from the catalogue; the browser's prices are never trusted. */
    private List<Order.Item> priceItems(List<LineRequest> lines) {
        if (lines == null || lines.isEmpty()) throw new IllegalArgumentException("Your cart is empty");
        if (lines.size() > 50) throw new IllegalArgumentException("Too many items in one order");
        Map<String, Integer> qty = new LinkedHashMap<>();
        for (LineRequest l : lines) {
            if (l == null || l.productId() == null || l.quantity() < 1 || l.quantity() > 20)
                throw new IllegalArgumentException("Each item quantity must be between 1 and 20");
            qty.merge(l.productId(), l.quantity(), Integer::sum);
        }
        List<Order.Item> items = new ArrayList<>();
        for (var e : qty.entrySet()) {
            Product p = products.findById(e.getKey())
                    .orElseThrow(() -> new IllegalArgumentException("A product in your cart is no longer available"));
            if (Boolean.TRUE.equals(p.getHidden())) throw new IllegalArgumentException(p.getName() + " is no longer available");
            if (p.getStock() != null && p.getStock() < e.getValue())
                throw new IllegalArgumentException(p.getStock() == 0 ? p.getName() + " is out of stock"
                        : "Only " + p.getStock() + " left of " + p.getName());
            double unit = p.getSalePrice() != null && p.getSalePrice() < p.getPrice() ? p.getSalePrice() : p.getPrice();
            Order.Item it = new Order.Item();
            it.setProductId(p.getId());
            it.setName(p.getName());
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
        return "BD-" + date + "-" + System.currentTimeMillis() % 1000000;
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
        o = orders.save(o);
        audit.info("ORDER_PLACED", o.getOrderNumber(), pay + " " + o.getTotal());
        return o;
    }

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

    /** Marks an online order paid after the Razorpay signature checks out. Safe to call twice. */
    public Order markPaid(Order o, String paymentId, String source) {
        if ("PAID".equals(o.getPaymentStatus())) return o;
        if ("CANCELLED".equals(o.getStatus())) {
            audit.alert("PAYMENT_ON_CANCELLED_ORDER", o.getOrderNumber(), "Payment " + paymentId + " needs a manual refund");
        }
        o.setRazorpayPaymentId(paymentId);
        o.setPaymentStatus("PAID");
        if ("PENDING_PAYMENT".equals(o.getStatus())) addEvent(o, "PLACED", "Payment received (" + source + ")", "system");
        audit.info("PAYMENT_CAPTURED", o.getOrderNumber(), paymentId);
        return orders.save(o);
    }

    public Order verifyPayment(String customerId, String orderNumber, String rzpOrderId, String paymentId, String signature) {
        Order o = getForCustomer(customerId, orderNumber);
        if (!Objects.equals(o.getRazorpayOrderId(), rzpOrderId) || !razorpay.verifyPayment(rzpOrderId, paymentId, signature)) {
            audit.alert("PAYMENT_SIGNATURE_INVALID", orderNumber, "Payment " + paymentId);
            throw new IllegalArgumentException("Payment could not be verified. If money was deducted it will be confirmed or refunded automatically.");
        }
        return markPaid(o, paymentId, "checkout");
    }

    /** Razorpay webhook: payment.captured / order.paid confirm orders even if the browser closed early. */
    public void webhook(String body, String signature) {
        if (!razorpay.verifyWebhook(body, signature)) {
            audit.alert("WEBHOOK_SIGNATURE_INVALID", null, null);
            throw ApiException.unauthorized("Invalid signature");
        }
        try {
            var root = new tools.jackson.databind.ObjectMapper().readTree(body);
            var pay = root.path("payload").path("payment").path("entity");
            String event = root.path("event").asText();
            if (("payment.captured".equals(event) || "order.paid".equals(event)) && pay.has("order_id")) {
                orders.findByRazorpayOrderId(pay.get("order_id").asText())
                        .ifPresent(o -> markPaid(o, pay.path("id").asText(), "webhook"));
            }
        } catch (tools.jackson.core.JacksonException e) {
            throw new IllegalArgumentException("Bad webhook body");
        }
    }

    public Order cancelByCustomer(String customerId, String orderNumber, String reason) {
        Order o = getForCustomer(customerId, orderNumber);
        if (!CUSTOMER_CANCELLABLE.contains(o.getStatus()))
            throw new IllegalArgumentException("This order can no longer be cancelled. You can request a return after delivery.");
        return cancel(o, reason == null || reason.isBlank() ? "Cancelled by customer" : reason, "customer");
    }

    private Order cancel(Order o, String reason, String by) {
        stock.release(o);
        o.setCancelReason(reason.substring(0, Math.min(300, reason.length())));
        addEvent(o, "CANCELLED", reason, by);
        if ("PAID".equals(o.getPaymentStatus())) refund(o, o.getTotal() - o.getRefundedAmount(), "Order cancelled");
        audit.info("ORDER_CANCELLED", o.getOrderNumber(), reason);
        return orders.save(o);
    }

    /** Refunds through Razorpay for online payments; other methods are marked for a manual refund. */
    public void refund(Order o, double amount, String why) {
        amount = round(amount);
        if (amount <= 0) return;
        if (amount > o.getTotal() - o.getRefundedAmount() + 0.001) throw new IllegalArgumentException("Refund is more than the amount paid");
        if ("ONLINE".equals(o.getPaymentMethod()) && o.getRazorpayPaymentId() != null) {
            try {
                String id = razorpay.refund(o.getRazorpayPaymentId(), amount);
                addNote(o, "Refund of ₹" + amount + " started (" + id + "): " + why);
            } catch (RuntimeException e) {
                audit.alert("REFUND_FAILED", o.getOrderNumber(), e.getMessage());
                throw new IllegalArgumentException("Refund through Razorpay failed; please retry or refund from the Razorpay dashboard");
            }
        } else {
            addNote(o, "Refund of ₹" + amount + " to be paid manually: " + why);
        }
        o.setRefundedAmount(round(o.getRefundedAmount() + amount));
        o.setPaymentStatus(o.getRefundedAmount() >= o.getTotal() - 0.001 ? "REFUNDED" : "PARTIALLY_REFUNDED");
        audit.info("REFUND", o.getOrderNumber(), "₹" + amount + " " + why);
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
        if ("CANCELLED".equals(status)) return cancel(o, note == null || note.isBlank() ? "Cancelled by store" : note, by);
        if (courier != null && !courier.isBlank()) o.setCourier(courier.trim());
        if (tracking != null && !tracking.isBlank()) o.setTrackingNumber(tracking.trim());
        if ("CONFIRMED".equals(status) && o.getInvoiceNumber() == null) {
            o.setInvoiceNumber(String.format("INV-%d-%05d", LocalDate.now().getYear(), orders.countByInvoiceNumberNotNull() + 1));
            o.setInvoiceDate(LocalDateTime.now());
        }
        if (Set.of("DELIVERED", "PICKED_UP").contains(status) && !"ONLINE".equals(o.getPaymentMethod())
                && "PENDING".equals(o.getPaymentStatus())) {
            o.setPaymentStatus("PAID"); // cash / WhatsApp payment collected on handover
        }
        addEvent(o, status, note, by);
        audit.info("ORDER_STATUS", o.getOrderNumber(), status);
        return orders.save(o);
    }

    public org.springframework.data.domain.Page<Order> list(String status, int page, int size) {
        var p = org.springframework.data.domain.PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        return status == null || status.isBlank() ? orders.findAllByOrderByCreatedAtDesc(p) : orders.findByStatusOrderByCreatedAtDesc(status, p);
    }

    /** Unpaid online orders older than 30 minutes are cancelled and their stock released. */
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 600_000, initialDelay = 120_000)
    public void expireUnpaid() {
        for (Order o : orders.findByStatusAndCreatedAtBefore("PENDING_PAYMENT", LocalDateTime.now().minusMinutes(30))) {
            cancel(o, "Payment not completed in time", "system");
        }
    }

    public Order save(Order o) { return orders.save(o); }
}
