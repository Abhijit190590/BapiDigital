package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A return request from before returns were removed. Kept only so that customers can still download and erase their data. */
@Data
@Document(collection = "returns")
public class ReturnRequest {
    @Id
    private String id;
    @Indexed(unique = true)
    private String number;            // RR-20261212-4821
    @Indexed
    private String orderNumber;
    @Indexed
    private String customerId;
    /** RETURN (refund) or REPLACEMENT */
    private String type;
    private List<Order.Item> items = new ArrayList<>();
    private String reason;            // DAMAGED, WRONG_ITEM, NOT_AS_DESCRIBED, QUALITY, OTHER
    private String details;
    /** REQUESTED, APPROVED, REJECTED, RECEIVED, REFUNDED, REPLACED */
    @Indexed
    private String status = "REQUESTED";
    private double refundAmount;
    private List<Order.StatusEvent> history = new ArrayList<>();
    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime updatedAt = LocalDateTime.now();
}
