package com.bapidigital.service;

import com.bapidigital.model.Order;
import com.bapidigital.model.Product;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** Atomic stock changes. Products with stock = null are not tracked and are always available. */
@Service
public class StockService {

    private final MongoTemplate mongo;

    public StockService(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    /** Takes stock for every item, or none: on a shortage the items already taken are put back. */
    public void reserve(Order order) {
        List<Order.Item> done = new ArrayList<>();
        for (Order.Item it : order.getItems()) {
            Query q = Query.query(Criteria.where("_id").is(it.getProductId())
                    .orOperator(Criteria.where("stock").is(null), Criteria.where("stock").gte(it.getQuantity())));
            q.fields().include("stock"); // the photos are not needed here
            Product p = mongo.findOne(q, Product.class);
            if (p == null) {
                release(done);
                throw new IllegalArgumentException("Sorry, only limited stock is left of " + it.getName() + ". Please reduce the quantity.");
            }
            if (p.getStock() != null) {
                Query take = Query.query(Criteria.where("_id").is(it.getProductId()).and("stock").gte(it.getQuantity()));
                if (mongo.updateFirst(take, new Update().inc("stock", -it.getQuantity()), Product.class).getModifiedCount() == 0) {
                    release(done);
                    throw new IllegalArgumentException("Sorry, " + it.getName() + " just went out of stock.");
                }
                done.add(it);
            }
        }
        order.setStockReserved(true);
    }

    public void release(Order order) {
        if (!order.isStockReserved()) return;
        release(order.getItems());
        order.setStockReserved(false);
    }

    /** Returns the units of an order that has already been saved as no longer holding stock. */
    void putBack(Order order) { release(order.getItems()); }

    private void release(List<Order.Item> items) {
        for (Order.Item it : items) {
            Query q = Query.query(Criteria.where("_id").is(it.getProductId()).and("stock").ne(null));
            mongo.updateFirst(q, new Update().inc("stock", it.getQuantity()), Product.class);
        }
    }
}
