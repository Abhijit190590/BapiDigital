package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.*;
import com.bapidigital.repository.OrderRepository;
import com.bapidigital.repository.ProductRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class OrderService {

    /** Allowed status changes. Orders are collected from the store; the delivery steps only finish orders from before that. */
    public static final Map<String, Set<String>> NEXT = Map.of(
            "PLACED", Set.of("CONFIRMED", "CANCELLED"),
            "CONFIRMED", Set.of("PACKED", "CANCELLED"),
            "PACKED", Set.of("SHIPPED", "READY_FOR_PICKUP", "CANCELLED"),
            "SHIPPED", Set.of("OUT_FOR_DELIVERY", "DELIVERED", "RETURNED_TO_STORE"),
            "OUT_FOR_DELIVERY", Set.of("DELIVERED", "RETURNED_TO_STORE"),
            // The courier could not deliver it: send it again, or cancel (which returns the stock)
            "RETURNED_TO_STORE", Set.of("SHIPPED", "CANCELLED"),
            "READY_FOR_PICKUP", Set.of("PICKED_UP", "CANCELLED"));
    /** A customer may cancel before the order is packed. */
    private static final Set<String> CUSTOMER_CANCELLABLE = Set.of("PLACED", "CONFIRMED");

    private final OrderRepository orders;
    private final ProductRepository products;
    private final CustomerService customers;
    private final LegalService legal;
    private final StockService stock;
    private final AuditService audit;
    private final OrderStore store;
    private final Counters counters;
    private final SecureRandom random = new SecureRandom();
    /** Orders one customer may have waiting without paying; each one holds stock. */
    static final int MAX_UNPAID = 10;

    public OrderService(OrderRepository orders, ProductRepository products, CustomerService customers, LegalService legal,
                        StockService stock, AuditService audit, OrderStore store, Counters counters) {
        this.store = store;
        this.counters = counters;
        this.orders = orders;
        this.products = products;
        this.customers = customers;
        this.legal = legal;
        this.stock = stock;
        this.audit = audit;
    }

    public record LineRequest(String productId, int quantity) {}
    /** requestId: the same for a repeated checkout. expectedTotal: what the customer saw. Both may be missing. */
    public record PlaceRequest(List<LineRequest> items, String paymentMethod, String note, boolean acceptTerms, String requestId, Double expectedTotal) {}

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
        if (!r.acceptTerms()) throw new IllegalArgumentException("Please accept the Terms and policies to place the order");
        Customer c = customers.get(customerId);
        if (!c.isActive()) throw ApiException.forbidden("Your account is suspended");
        if (c.getDeletionRequestedAt() != null)
            throw new IllegalArgumentException("You withdrew your consent or asked us to close your account. Open My account, Privacy & data, to use it again.");
        String requestId = r.requestId() == null || !r.requestId().matches("[A-Za-z0-9-]{8,64}") ? null : r.requestId();
        if (requestId != null) {
            Optional<Order> earlier = orders.findByCustomerIdAndRequestId(customerId, requestId);
            if (earlier.isPresent()) return earlier.get();
        }
        if (orders.countByCustomerIdAndStatusInAndPaymentStatusIn(customerId, List.of("PLACED"), List.of("PENDING")) >= MAX_UNPAID)
            throw ApiException.tooMany("You have " + MAX_UNPAID + " orders waiting for confirmation. Please finish or cancel one first.");
        BusinessInfo biz = legal.info();
        String pay = r.paymentMethod() == null ? "" : r.paymentMethod();
        switch (pay) {
            case "STORE" -> { }
            case "WHATSAPP" -> { if (!biz.isWhatsappOrderEnabled()) throw new IllegalArgumentException("WhatsApp ordering is not available"); }
            default -> throw new IllegalArgumentException("Please choose a payment method");
        }
        Order o = new Order();
        o.setItems(priceItems(r.items()));
        o.setFulfilment("PICKUP");
        o.setSubtotal(round(o.getItems().stream().mapToDouble(Order.Item::getLineTotal).sum()));
        o.setTotal(o.getSubtotal());
        if (r.expectedTotal() != null && Math.abs(r.expectedTotal() - o.getTotal()) > 0.005)
            throw ApiException.conflict("The price has changed. The new total is ₹" + money(o.getTotal()) + ". Please check your order and place it again.");
        o.setRequestId(requestId);
        o.setCustomerId(c.getId());
        o.setCustomerName(c.getName());
        o.setCustomerEmail(c.getEmail());
        o.setCustomerPhone(c.getPhone());
        o.setPaymentMethod(pay);
        o.setCustomerNote(r.note() == null ? null : r.note().substring(0, Math.min(500, r.note().length())));
        o.setOrderNumber(newOrderNumber());
        stock.reserve(o);
        addEvent(o, "PLACED", "WHATSAPP".equals(pay) ? "Order sent on WhatsApp" : "Pay at the store", "customer");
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

    public Order cancelByCustomer(String customerId, String orderNumber, String reason) {
        Order o = getForCustomer(customerId, orderNumber);
        if (!CUSTOMER_CANCELLABLE.contains(o.getStatus()))
            throw new IllegalArgumentException("This order can no longer be cancelled. Please contact us about it.");
        return cancel(o, reason == null || reason.isBlank() ? "Cancelled by customer" : cut(reason, 300), "customer");
    }

    /** The cancellation is saved first. Only the request that saved it returns the stock. */
    private Order cancel(Order o, String reason, String by) {
        boolean hadStock = o.isStockReserved();
        o.setStockReserved(false);
        o.setCancelReason(cut(reason, 300));
        addEvent(o, "CANCELLED", cut(reason, 300), by);
        o = store.save(o);
        if (hadStock) stock.putBack(o);
        audit.info("ORDER_CANCELLED", o.getOrderNumber(), reason);
        return o;
    }

    /** Customers see "store" instead of staff usernames, which are half of a staff login. For replies only, never saved. */
    public static void hideStaff(List<Order.StatusEvent> history) {
        history.forEach(h -> { if (h.getBy() != null && !Set.of("customer", "system").contains(h.getBy())) h.setBy("store"); });
    }

    private static String cut(String s, int n) { return s == null ? null : s.substring(0, Math.min(n, s.length())); }

    /** Staff moves an order to its next status, optionally with courier and tracking number. */
    public Order updateStatus(String orderNumber, String status, String note, String courier, String tracking, String by) {
        Order o = get(orderNumber);
        if (!NEXT.getOrDefault(o.getStatus(), Set.of()).contains(status))
            throw new IllegalArgumentException("Cannot change status from " + o.getStatus() + " to " + status);
        if ("PICKUP".equals(o.getFulfilment()) && Set.of("SHIPPED", "OUT_FOR_DELIVERY", "DELIVERED").contains(status))
            throw new IllegalArgumentException("This is a store-pickup order");
        if ("DELIVERY".equals(o.getFulfilment()) && Set.of("READY_FOR_PICKUP", "PICKED_UP").contains(status))
            throw new IllegalArgumentException("This is a delivery order");
        note = cut(note, 500);
        if ("CANCELLED".equals(status)) return cancel(o, note == null || note.isBlank() ? "Cancelled by store" : note, by);
        if (courier != null && !courier.isBlank()) o.setCourier(cut(courier.trim(), 60));
        if (tracking != null && !tracking.isBlank()) o.setTrackingNumber(cut(tracking.trim(), 60));
        if (Set.of("DELIVERED", "PICKED_UP").contains(status) && "PENDING".equals(o.getPaymentStatus())) {
            o.setPaymentStatus("PAID"); // the customer pays when collecting the order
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
}
