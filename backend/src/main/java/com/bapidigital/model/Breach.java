package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A personal data breach, with everything DPDP Act section 8(6) and rule 7 ask for. */
@Data
@Document(collection = "breaches")
public class Breach {
    @Id
    private String id;
    private String nature;             // what happened
    private String extent;             // whose data and how much
    private String location;           // where, e.g. the database or a lost phone
    private LocalDateTime occurredAt;
    private LocalDateTime awareAt;     // the 72 hours run from here
    private String consequences;       // what it may mean for the customer
    private String measures;           // what the store did about it
    private String safetySteps;        // what the customer can do
    private String cause;              // events and reasons leading to it
    private String personFindings;     // findings about who caused it
    private String prevention;         // steps against a repeat

    private boolean allCustomers = true;
    private List<String> affectedEmails = new ArrayList<>();

    private LocalDateTime boardToldAt;       // first intimation, "without delay"
    private LocalDateTime boardReportAt;     // detailed report, within 72 hours
    private LocalDateTime customersToldAt;   // notice shown in customer accounts
    private LocalDateTime createdAt = LocalDateTime.now();
    private String createdBy;
}
