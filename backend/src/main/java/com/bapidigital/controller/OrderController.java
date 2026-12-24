package com.bapidigital.controller;

import com.bapidigital.model.Order;
import com.bapidigital.service.LegalService;
import com.bapidigital.service.OrderService;
import com.bapidigital.service.RazorpayClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Customer orders and payments. Staff order management is in AdminOrderController. */
@RestController
public class OrderController {

    private final OrderService orders;
    private final RazorpayClient razorpay;
    private final LegalService legal;

    public OrderController(OrderService orders, RazorpayClient razorpay, LegalService legal) {
        this.orders = orders;
        this.razorpay = razorpay;
        this.legal = legal;
    }

    /** Public: which checkout options are available. */
    @GetMapping("/api/legal/checkout-options")
    public Map<String, Object> options() {
        var b = legal.info();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("online", b.isOnlinePaymentEnabled() && razorpay.configured());
        m.put("razorpayKeyId", razorpay.configured() ? razorpay.keyId() : "");
        m.put("testMode", razorpay.testMode());
        m.put("cod", b.isCodEnabled());
        m.put("whatsapp", b.isWhatsappOrderEnabled());
        m.put("pickup", b.isPickupEnabled());
        m.put("pickupAddress", b.getPickupAddress() == null ? "" : b.getPickupAddress());
        m.put("pickupHours", b.getPickupHours() == null ? "" : b.getPickupHours());
        m.put("shippingFee", b.getShippingFee() == null ? 0 : b.getShippingFee());
        m.put("freeShippingAbove", b.getFreeShippingAbove());
        m.put("returnWindowDays", b.getReturnWindowDays());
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

    @PostMapping("/api/payments/verify")
    public Order verify(@RequestBody Map<String, String> b, Principal p) {
        return forCustomer(orders.verifyPayment(p.getName(), b.get("orderNumber"), b.get("razorpay_order_id"),
                b.get("razorpay_payment_id"), b.get("razorpay_signature")));
    }

    /** Staff usernames are half of a staff login, so customers do not get them. The change is only in the reply. */
    private static Order forCustomer(Order o) {
        hideStaff(o.getHistory());
        return o;
    }

    static void hideStaff(List<Order.StatusEvent> history) {
        history.forEach(h -> { if (h.getBy() != null && !java.util.Set.of("customer", "system").contains(h.getBy())) h.setBy("store"); });
    }

    @PostMapping("/api/payments/webhook")
    public ResponseEntity<?> webhook(@RequestBody String body, @RequestHeader(value = "X-Razorpay-Signature", required = false) String sig) {
        orders.webhook(body, sig);
        return ResponseEntity.ok(Map.of("ok", true));
    }
}
