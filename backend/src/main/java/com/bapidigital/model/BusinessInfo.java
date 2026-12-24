package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Seller identity, contact, grievance officer and store rules, edited by the OWNER in the admin.
 * Shown publicly in the footer, on the contact/grievance pages and on invoices.
 * Nothing here is pre-filled: blank fields are simply not shown.
 */
@Data
@Document(collection = "business_info")
public class BusinessInfo {
    @Id
    private String id = "main";

    // Identity
    private String legalName;
    private String tradeName;
    private String registeredAddress;
    private String gstin;
    private String pan;
    private String email;
    private String phone;
    private String supportHours;

    // Grievance officer (Consumer Protection (E-Commerce) Rules, 2020)
    private String grievanceOfficerName;
    private String grievanceOfficerDesignation;
    private String grievanceOfficerEmail;
    private String grievanceOfficerPhone;

    // Who answers questions about personal data (DPDP Rules 2025, rule 9); the grievance officer if empty
    private String dataContactName;
    private String dataContactEmail;
    private String dataContactPhone;
    /** Complaint page of the Data Protection Board of India (rule 3). */
    private String boardComplaintUrl;

    // Store rules
    private Integer returnWindowDays = 7;
    private Double shippingFee = 0.0;
    private Double freeShippingAbove;
    private boolean pickupEnabled = true;
    private String pickupAddress;
    private String pickupHours;
    private boolean onlinePaymentEnabled = true;
    private boolean codEnabled = false;
    private boolean whatsappOrderEnabled = true;
    /** Days to keep closed orders before personal details are anonymised (tax law usually needs years). */
    private Integer orderRetentionDays = 2920;
    /** Days to keep audit log entries. */
    private Integer auditRetentionDays = 365;
    /** Days after a deletion request before the account is erased automatically. */
    private Integer deletionGraceDays = 15;

    /** Days to keep a finished complaint before personal details are removed. */
    private Integer complaintRetentionDays = 1095;
    /** Days without a sign-in after which an account counts as unused. */
    private Integer inactiveAccountDays = 1095;
    /** Show the number of visitors in the store's footer. */
    private boolean showVisitorCount = true;

    private LocalDateTime updatedAt;
    private String updatedBy;
}
