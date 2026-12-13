package com.bapidigital.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A shopper account. Passwords are stored only as BCrypt hashes. */
@Data
@Document(collection = "customers")
public class Customer {

    @Id
    private String id;

    @Indexed(unique = true)
    private String email;          // always lower-case

    private String name;
    private String phone;

    @JsonIgnore
    private String passwordHash;

    /** False when blocked by an admin; blocked customers cannot log in or order. */
    private boolean active = true;

    /** Incremented to invalidate all existing login tokens (logout everywhere, block, password change). */
    @JsonIgnore
    private int tokenVersion = 0;

    private List<Address> addresses = new ArrayList<>();

    /** Every consent the customer gave or withdrew, with the policy version it referred to. */
    private List<ConsentRecord> consents = new ArrayList<>();

    private boolean marketingOptIn = false;

    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime lastLoginAt;

    /** Set when the customer asks for account deletion; processed by an admin or the retention job. */
    private LocalDateTime deletionRequestedAt;

    @Data
    public static class Address {
        private String label;      // e.g. Home
        private String name;
        private String phone;
        private String line1;
        private String line2;
        private String city;
        private String state;
        private String pincode;
    }

    @Data
    public static class ConsentRecord {
        private String type;           // TERMS, PRIVACY, MARKETING, COOKIES
        private Integer policyVersion; // version accepted, if a policy
        private boolean granted;
        private LocalDateTime at = LocalDateTime.now();
        private String ip;
    }
}
