package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Append-only record of security-relevant and admin actions.
 * There is no API to edit or delete entries; old entries are removed only by the retention job.
 */
@Data
@Document(collection = "audit_logs")
public class AuditLog {
    @Id
    private String id;
    @Indexed
    private LocalDateTime at = LocalDateTime.now();
    private String actor;      // username / customer email / "system" / "anonymous"
    private String actorRole;  // OWNER, MANAGER, SUPPORT, CUSTOMER, SYSTEM
    @Indexed
    private String action;     // e.g. LOGIN_SUCCESS, LOGIN_FAILED, PRODUCT_UPDATE, ORDER_STATUS
    private String target;     // id of the affected object
    private String details;
    private String ip;         // as reported; a caller can fake this
    private String via;        // the address that really connected, when it is different
    /** INFO, WARN (suspicious), ALERT (possible incident) */
    @Indexed
    private String severity = "INFO";
}
