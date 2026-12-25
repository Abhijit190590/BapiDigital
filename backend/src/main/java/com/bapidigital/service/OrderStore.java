package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.Order;
import com.bapidigital.repository.OrderRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.NoSuchElementException;
import java.util.function.Consumer;

/**
 * Saves an order only if nobody changed it since it was read. Without this, two simultaneous cancels, refunds or
 * payment messages would each act on the same old copy (and refund twice).
 */
@Component
public class OrderStore {

    private final MongoTemplate mongo;
    private final OrderRepository orders;

    public OrderStore(MongoTemplate mongo, OrderRepository orders) {
        this.mongo = mongo;
        this.orders = orders;
    }

    /** False when the order was changed by somebody else in the meantime; nothing is written then. */
    public boolean trySave(Order o) {
        long was = o.getRev();
        // Orders from before this field existed have no "rev" stored, which counts as 0
        Criteria same = was == 0 ? new Criteria().orOperator(Criteria.where("rev").is(0L), Criteria.where("rev").exists(false))
                : Criteria.where("rev").is(was);
        o.setRev(was + 1);
        if (mongo.replace(Query.query(new Criteria().andOperator(Criteria.where("_id").is(o.getId()), same)), o).getMatchedCount() == 1) return true;
        o.setRev(was);
        return false;
    }

    public Order save(Order o) {
        if (!trySave(o)) throw ApiException.conflict("This order was changed a moment ago. Reload the page and try again.");
        return o;
    }

    /** For changes that must be recorded: reads the newest copy, applies the change and tries again if somebody was faster. */
    public Order change(String orderNumber, Consumer<Order> change) {
        for (int i = 0; i < 20; i++) {
            Order o = orders.findByOrderNumber(orderNumber).orElseThrow(() -> new NoSuchElementException("Order not found"));
            change.accept(o);
            if (trySave(o)) return o;
        }
        throw ApiException.conflict("This order is being changed right now. Please try again.");
    }
}
