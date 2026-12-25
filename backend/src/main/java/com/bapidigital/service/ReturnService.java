package com.bapidigital.service;

import com.bapidigital.model.Order;
import com.bapidigital.model.Product;
import com.bapidigital.model.ReturnRequest;
import com.bapidigital.repository.ProductRepository;
import com.bapidigital.repository.ReturnRequestRepository;
import com.bapidigital.config.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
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
    private final OrderStore store;
    private final MongoTemplate mongo;
    private final java.security.SecureRandom random = new java.security.SecureRandom();

    public ReturnService(ReturnRequestRepository repo, OrderService orders, ProductRepository products,
                         LegalService legal, AuditService audit, OrderStore store, MongoTemplate mongo) {
        this.store = store;
        this.mongo = mongo;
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
        // Later notes on the order must not extend the return window, so the handover itself counts
        LocalDateTime done = o.getHistory().stream().filter(e -> Set.of("DELIVERED", "PICKED_UP").contains(e.getStatus()))
                .map(Order.StatusEvent::getAt).findFirst().orElse(o.getUpdatedAt());
        int days = Optional.ofNullable(legal.info().getReturnWindowDays()).orElse(7);
        if (done.plusDays(days).isBefore(LocalDateTime.now()))
            throw new IllegalArgumentException("The " + days + "-day return window for this order has ended");
        String type = "REPLACEMENT".equals(r.type()) ? "REPLACEMENT" : "RETURN";
        if (r.reason() == null || r.reason().isBlank()) throw new IllegalArgumentException("Please choose a reason");
        if (r.items() == null || r.items().isEmpty()) throw new IllegalArgumentException("Choose at least one item");
        ReturnRequest rr = new ReturnRequest();
        Map<String, Integer> wanted = new LinkedHashMap<>(); // the same item on two lines counts together
        for (ItemRequest ir : r.items()) {
            if (ir == null || ir.productId() == null || ir.quantity() < 1 || ir.quantity() > 20) throw new IllegalArgumentException("Choose how many of which item to return");
            wanted.merge(ir.productId(), ir.quantity(), Integer::sum);
        }
        wanted.forEach((id, n) -> rr.getItems().add(pick(o, id, n)));
        rr.setOrderNumber(o.getOrderNumber());
        rr.setCustomerId(customerId);
        rr.setType(type);
        rr.setReason(r.reason().substring(0, Math.min(40, r.reason().length())));
        rr.setDetails(r.details() == null ? null : r.details().substring(0, Math.min(1000, r.details().length())));
        rr.setRefundAmount(OrderService.round(rr.getItems().stream().mapToDouble(Order.Item::getLineTotal).sum()));
        event(rr, "REQUESTED", null, "customer");
        store.save(o); // fails if another request for this order was faster, so units cannot be returned twice
        ReturnRequest saved;
        try {
            saved = insert(rr);
        } catch (RuntimeException e) {
            giveBack(rr);
            throw e;
        }
        audit.info("RETURN_REQUESTED", saved.getNumber(), o.getOrderNumber());
        return saved;
    }

    private ReturnRequest insert(ReturnRequest rr) {
        for (int i = 0; ; i++) {
            rr.setNumber("RR-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "-" + (100_000 + random.nextInt(900_000)));
            try { return repo.save(rr); } catch (DuplicateKeyException e) { if (i == 5) throw e; }
        }
    }

    /** The units of a refused return may be asked for again. */
    private void giveBack(ReturnRequest r) {
        store.change(r.getOrderNumber(), o -> r.getItems().forEach(it -> o.getItems().stream()
                .filter(x -> x.getProductId().equals(it.getProductId())).findFirst()
                .ifPresent(x -> x.setReturning(Math.max(0, x.getReturning() - it.getQuantity())))));
    }

    /** Checks the item was in the order, is returnable, and is not already being returned. */
    private Order.Item pick(Order o, String productId, int quantity) {
        Order.Item orig = o.getItems().stream().filter(i -> i.getProductId().equals(productId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("That item is not in this order"));
        Product p = products.findLight(productId).orElse(null);
        if (p != null && Boolean.FALSE.equals(p.getReturnable()))
            throw new IllegalArgumentException(orig.getName() + " is not returnable (see the product page)");
        int already = repo.findByOrderNumber(o.getOrderNumber()).stream()
                .filter(x -> !"REJECTED".equals(x.getStatus()))
                .flatMap(x -> x.getItems().stream()).filter(i -> i.getProductId().equals(productId))
                .mapToInt(Order.Item::getQuantity).sum();
        already = Math.max(already, orig.getReturning());
        if (quantity + already > orig.getQuantity())
            throw new IllegalArgumentException("Invalid return quantity for " + orig.getName());
        orig.setReturning(already + quantity);
        Order.Item it = new Order.Item();
        it.setProductId(orig.getProductId());
        it.setName(orig.getName());
        it.setUnitPrice(orig.getUnitPrice());
        it.setQuantity(quantity);
        it.setLineTotal(OrderService.round(orig.getUnitPrice() * quantity));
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
        double amt = refundAmount != null ? refundAmount : r.getRefundAmount();
        if ("REFUNDED".equals(status)) {
            if (!(amt >= 0 && amt <= r.getRefundAmount())) throw new IllegalArgumentException("Refund must be between 0 and " + r.getRefundAmount());
            if (OrderService.round(amt) > OrderService.refundable(orders.get(r.getOrderNumber())))
                throw new IllegalArgumentException("Refund is more than what is left of this order's payment");
            r.setRefundAmount(amt);
        }
        String was = r.getStatus();
        event(r, status, note == null ? null : note.substring(0, Math.min(500, note.length())), by);
        // Only one of two simultaneous clicks finds the request still in its old status
        if (mongo.replace(Query.query(Criteria.where("_id").is(r.getId()).and("status").is(was)), r).getMatchedCount() == 0)
            throw ApiException.conflict("This return was changed a moment ago. Reload the page and try again.");
        audit.info("RETURN_" + status, r.getNumber(), note);
        if ("REJECTED".equals(status)) giveBack(r);
        if ("REFUNDED".equals(status)) orders.refund(r.getOrderNumber(), amt, "Return " + r.getNumber());
        return r;
    }
}
