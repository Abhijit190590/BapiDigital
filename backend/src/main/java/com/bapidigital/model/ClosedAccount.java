package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * A closed customer account, locked away until it may be erased. DPDP Rules 2025, rule 8(3): personal data and logs
 * are kept for at least one year from the processing, even if the customer deletes the account, then erased.
 * Nobody can sign in with it and staff do not see it; only the owner can open it, and that is written to the audit log.
 */
@Data
@Document(collection = "closed_accounts")
public class ClosedAccount {
    @Id
    private String id;                 // the old customer id
    private Customer account;
    private LocalDateTime closedAt = LocalDateTime.now();
    private String closedBy;
    private String reason;             // REQUESTED, CONSENT_WITHDRAWN, INACTIVE, CLOSED_BY_STORE
    @Indexed
    private LocalDateTime eraseAfter;
}
