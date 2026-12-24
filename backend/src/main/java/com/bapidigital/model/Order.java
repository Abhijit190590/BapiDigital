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
    /** PENDING, PAID, FAILED, REFUNDED, PARTIALLY_REFUNDED */
    private String paymentStatus = "PENDING";
    private String razorpayOrderId;
    private String razorpayPaymentId;
    private double refundedAmount;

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
        private double unitPrice;
        private int quantity;
        private double lineTotal;
    }

    @Data
    public static class StatusEvent {
        private String status;
        private String note;
        private String by;
        private LocalDateTime at = LocalDateTime.now();
    }
}
