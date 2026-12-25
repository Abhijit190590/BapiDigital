package com.bapidigital.controller;

import com.bapidigital.model.Order;
import com.bapidigital.service.LegalService;
import com.bapidigital.service.OrderService;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Customer orders. Staff order management is in AdminOpsController. */
@RestController
public class OrderController {

    private final OrderService orders;
    private final LegalService legal;

    public OrderController(OrderService orders, LegalService legal) {
        this.orders = orders;
        this.legal = legal;
    }

    /** Public: which checkout options are available. */
    @GetMapping("/api/legal/checkout-options")
    public Map<String, Object> options() {
        var b = legal.info();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("whatsapp", b.isWhatsappOrderEnabled());
        m.put("pickupAddress", b.getPickupAddress() == null ? "" : b.getPickupAddress());
        m.put("pickupHours", b.getPickupHours() == null ? "" : b.getPickupHours());
        return m;
    }

    @PostMapping("/api/orders")
    public Order place(@RequestBody OrderService.PlaceRequest r, Principal p) {
        return forCustomer(orders.place(p.getName(), r));
    }

    @GetMapping("/api/orders")
    public List<Order> mine(Principal p) {
        return orders.forCustomer(p.getName()).stream().map(OrderController::forCustomer).toList();
    }

    @GetMapping("/api/orders/{number}")
    public Order one(@PathVariable String number, Principal p) {
        return forCustomer(orders.getForCustomer(p.getName(), number));
    }

    @PostMapping("/api/orders/{number}/cancel")
    public Order cancel(@PathVariable String number, @RequestBody(required = false) Map<String, String> body, Principal p) {
        return forCustomer(orders.cancelByCustomer(p.getName(), number, body == null ? null : body.get("reason")));
    }

    /** Staff usernames are half of a staff login, so customers do not get them. The change is only in the reply. */
    private static Order forCustomer(Order o) {
        OrderService.hideStaff(o.getHistory());
        return o;
    }
}
