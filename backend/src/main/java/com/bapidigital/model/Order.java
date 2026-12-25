package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A customer order. Prices are copied from the catalogue when the order is placed. */
@Data
@Document(collection = "orders")
@org.springframework.data.mongodb.core.index.CompoundIndex(name = "customer_request", def = "{'customerId': 1, 'requestId': 1}", unique = true,
        partialFilter = "{'requestId': {'$type': 'string'}}")
@org.springframework.data.mongodb.core.index.CompoundIndex(name = "status_created", def = "{'status': 1, 'createdAt': -1}")
public class Order {

    @Id
    private String id;
    @Indexed(unique = true)
    private String orderNumber;          // BD-20261212-4821
    @Indexed
    private String customerId;
    private String customerName;
    private String customerEmail;
    private String customerPhone;

    private List<Item> items = new ArrayList<>();
    private double subtotal;
    private double shippingFee;
    private double total;

    /** DELIVERY or PICKUP (collect from the store). */
    private String fulfilment;
    private Customer.Address shippingAddress;

    /** ONLINE (Razorpay), COD (cash on delivery / pay at store) or WHATSAPP. */
    private String paymentMethod;
    /** PENDING, PAID, FAILED, REFUND_PENDING (not finished, or it failed and staff must retry), REFUNDED, PARTIALLY_REFUNDED */
    private String paymentStatus = "PENDING";
    @Indexed
    private String razorpayOrderId;
    @Indexed
    private String razorpayPaymentId;
    /** Money really sent back so far. Refunds still under way are only in the list below. */
    private double refundedAmount;
    private List<Refund> refunds = new ArrayList<>();

    /** See OrderService.STATUSES. */
    @Indexed
    private String status;
    private List<StatusEvent> history = new ArrayList<>();
    private String courier;
    private String trackingNumber;
    private String cancelReason;
    private String customerNote;

    private String invoiceNumber;
    private LocalDateTime invoiceDate;
    private boolean stockReserved;
    /** The customer closed the account: personal details are hidden from staff until they are erased. */
    private boolean restricted;
    /** Sent by the checkout page, so the same checkout sent twice gives one order. */
    private String requestId;
    /** Goes up with every change, so two people changing one order cannot overwrite each other. See OrderStore. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private long rev;
    /** Personal details removed by the retention job. */
    private boolean anonymised;

    @Indexed
    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Data
    public static class Item {
        private String productId;
        private String name;
        private String image;
        private String hsnCode;   // for the invoice
        private double unitPrice;
        private int quantity;
        private double lineTotal;
        /** Units in a return request that was not rejected. */
        private int returning;
    }

    /** One refund. The key makes a repeated request to Razorpay count once. */
    @Data
    public static class Refund {
        @com.fasterxml.jackson.annotation.JsonIgnore
        private String key;
        private double amount;
        private String reason;
        /** PENDING, DONE or FAILED */
        private String status = "PENDING";
        private String gatewayId;
        private LocalDateTime at = LocalDateTime.now();
    }

    @Data
    public static class StatusEvent {
        private String status;
        private String note;
        private String by;
        private LocalDateTime at = LocalDateTime.now();
    }
}
