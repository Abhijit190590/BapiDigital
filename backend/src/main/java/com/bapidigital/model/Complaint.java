package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * A customer grievance. Rules: acknowledge within 48 hours, resolve within one month.
 * Anyone can file one (no account needed) and track it with the ticket number and email.
 */
@Data
@Document(collection = "complaints")
public class Complaint {
    @Id
    private String id;
    @Indexed(unique = true)
    private String ticket;            // GR-20261212-4821
    private String customerId;
    private String name;
    private String email;
    private String phone;
    private String orderNumber;
    /** ORDER, PAYMENT, PRODUCT, PICKUP, DAMAGED, PRIVACY, OTHER (older ones: DELIVERY, REFUND) */
    private String category;
    private String subject;
    private String message;
    /** OPEN, ACKNOWLEDGED, IN_PROGRESS, RESOLVED, CLOSED */
    @Indexed
    private String status = "OPEN";
    private String assignedTo;
    private List<Reply> replies = new ArrayList<>();
    @Indexed
    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime acknowledgedAt;
    private LocalDateTime resolvedAt;
    private LocalDateTime acknowledgeBy;
    private LocalDateTime resolveBy;
    /** The customer closed the account: contact details are hidden from staff until they are erased. */
    private boolean restricted;
    private boolean anonymised;

    @Data
    public static class Reply {
        private String by;            // staff username or "customer"
        private String message;
        /** Internal notes are visible to staff only. */
        private boolean internal;
        private LocalDateTime at = LocalDateTime.now();
    }
}
