package com.bapidigital.service;

import com.bapidigital.model.Order;
import com.bapidigital.model.Product;
import com.bapidigital.model.ReturnRequest;
import com.bapidigital.repository.ProductRepository;
import com.bapidigital.repository.ReturnRequestRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Returns, replacements and refunds after delivery or pickup. */
@Service
public class ReturnService {

    private static final Map<String, Set<String>> NEXT = Map.of(
            "REQUESTED", Set.of("APPROVED", "REJECTED"),
            "APPROVED", Set.of("RECEIVED", "REJECTED"),
            "RECEIVED", Set.of("REFUNDED", "REPLACED"),
            "REJECTED", Set.of(), "REFUNDED", Set.of(), "REPLACED", Set.of());

    private final ReturnRequestRepository repo;
    private final OrderService orders;
    private final ProductRepository products;
    private final LegalService legal;
    private final AuditService audit;

    public ReturnService(ReturnRequestRepository repo, OrderService orders, ProductRepository products,
                         LegalService legal, AuditService audit) {
        this.repo = repo;
        this.orders = orders;
        this.products = products;
        this.legal = legal;
        this.audit = audit;
    }

    public record ItemRequest(String productId, int quantity) {}
    public record CreateRequest(String orderNumber, String type, List<ItemRequest> items, String reason, String details) {}

    public List<ReturnRequest> forCustomer(String customerId) { return repo.findByCustomerIdOrderByCreatedAtDesc(customerId); }
    public List<ReturnRequest> all() { return repo.findAllByOrderByCreatedAtDesc(); }

    public ReturnRequest create(String customerId, CreateRequest r) {
        Order o = orders.getForCustomer(customerId, r.orderNumber());
        if (!Set.of("DELIVERED", "PICKED_UP").contains(o.getStatus()))
            throw new IllegalArgumentException("Returns can be requested after the order is delivered or picked up");
        LocalDateTime done = o.getHistory().isEmpty() ? o.getUpdatedAt() : o.getHistory().get(o.getHistory().size() - 1).getAt();
        int days = Optional.ofNullable(legal.info().getReturnWindowDays()).orElse(7);
        if (done.plusDays(days).isBefore(LocalDateTime.now()))
            throw new IllegalArgumentException("The " + days + "-day return window for this order has ended");
        String type = "REPLACEMENT".equals(r.type()) ? "REPLACEMENT" : "RETURN";
        if (r.reason() == null || r.reason().isBlank()) throw new IllegalArgumentException("Please choose a reason");
        if (r.items() == null || r.items().isEmpty()) throw new IllegalArgumentException("Choose at least one item");
        ReturnRequest rr = new ReturnRequest();
        for (ItemRequest ir : r.items()) rr.getItems().add(pick(o, ir, customerId));
        rr.setNumber("RR-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "-" + (1000 + new Random().nextInt(9000)));
        rr.setOrderNumber(o.getOrderNumber());
        rr.setCustomerId(customerId);
        rr.setType(type);
        rr.setReason(r.reason());
        rr.setDetails(r.details() == null ? null : r.details().substring(0, Math.min(1000, r.details().length())));
        rr.setRefundAmount(OrderService.round(rr.getItems().stream().mapToDouble(Order.Item::getLineTotal).sum()));
        event(rr, "REQUESTED", null, "customer");
        audit.info("RETURN_REQUESTED", rr.getNumber(), o.getOrderNumber());
        return repo.save(rr);
    }

    /** Checks the item was in the order, is returnable, and is not already being returned. */
    private Order.Item pick(Order o, ItemRequest ir, String customerId) {
        Order.Item orig = o.getItems().stream().filter(i -> i.getProductId().equals(ir.productId())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("That item is not in this order"));
        Product p = products.findById(ir.productId()).orElse(null);
        if (p != null && Boolean.FALSE.equals(p.getReturnable()))
            throw new IllegalArgumentException(orig.getName() + " is not returnable (see the product page)");
        int already = repo.findByOrderNumber(o.getOrderNumber()).stream()
                .filter(x -> !"REJECTED".equals(x.getStatus()))
                .flatMap(x -> x.getItems().stream()).filter(i -> i.getProductId().equals(ir.productId()))
                .mapToInt(Order.Item::getQuantity).sum();
        if (ir.quantity() < 1 || ir.quantity() + already > orig.getQuantity())
            throw new IllegalArgumentException("Invalid return quantity for " + orig.getName());
        Order.Item it = new Order.Item();
        it.setProductId(orig.getProductId());
        it.setName(orig.getName());
        it.setUnitPrice(orig.getUnitPrice());
        it.setQuantity(ir.quantity());
        it.setLineTotal(OrderService.round(orig.getUnitPrice() * ir.quantity()));
        return it;
    }

    private void event(ReturnRequest r, String status, String note, String by) {
        Order.StatusEvent e = new Order.StatusEvent();
        e.setStatus(status);
        e.setNote(note);
        e.setBy(by);
        r.getHistory().add(e);
        r.setStatus(status);
        r.setUpdatedAt(LocalDateTime.now());
    }

    /** Staff decision / progress. REFUNDED triggers the refund on the order. */
    public ReturnRequest update(String number, String status, String note, Double refundAmount, String by) {
        ReturnRequest r = repo.findByNumber(number).orElseThrow(() -> new NoSuchElementException("Return not found"));
        if (!NEXT.getOrDefault(r.getStatus(), Set.of()).contains(status))
            throw new IllegalArgumentException("Cannot change return from " + r.getStatus() + " to " + status);
        if ("REFUNDED".equals(status) && !"RETURN".equals(r.getType())) throw new IllegalArgumentException("This is a replacement request");
        if ("REPLACED".equals(status) && !"REPLACEMENT".equals(r.getType())) throw new IllegalArgumentException("This is a refund request");
        if ("REJECTED".equals(status) && (note == null || note.isBlank())) throw new IllegalArgumentException("Please give the reason for rejecting");
        if ("REFUNDED".equals(status)) {
            double amt = refundAmount != null ? refundAmount : r.getRefundAmount();
            if (amt < 0 || amt > r.getRefundAmount()) throw new IllegalArgumentException("Refund must be between 0 and " + r.getRefundAmount());
            Order o = orders.get(r.getOrderNumber());
            orders.refund(o, amt, "Return " + r.getNumber());
            orders.save(o);
            r.setRefundAmount(amt);
        }
        event(r, status, note, by);
        audit.info("RETURN_" + status, r.getNumber(), note);
        return repo.save(r);
    }
}
