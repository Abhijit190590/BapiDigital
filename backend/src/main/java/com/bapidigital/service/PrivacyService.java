package com.bapidigital.service;

import com.bapidigital.model.BusinessInfo;
import com.bapidigital.model.Customer;
import com.bapidigital.model.Order;
import com.bapidigital.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Data-subject rights (DPDP Act 2023): access (export), correction (profile edit), erasure (deletion request),
 * plus the retention job that anonymises old orders, erases accounts after the grace period and trims audit logs.
 */
@Service
public class PrivacyService {

    private static final Logger log = LoggerFactory.getLogger(PrivacyService.class);
    private final CustomerRepository customers;
    private final OrderRepository orders;
    private final ReturnRequestRepository returns;
    private final ComplaintRepository complaints;
    private final AuditLogRepository auditLogs;
    private final LegalService legal;
    private final AuditService audit;

    public PrivacyService(CustomerRepository customers, OrderRepository orders, ReturnRequestRepository returns,
                          ComplaintRepository complaints, AuditLogRepository auditLogs, LegalService legal, AuditService audit) {
        this.customers = customers;
        this.orders = orders;
        this.returns = returns;
        this.complaints = complaints;
        this.auditLogs = auditLogs;
        this.legal = legal;
        this.audit = audit;
    }

    /** Everything stored about the customer, as JSON-ready data. */
    public Map<String, Object> export(String customerId) {
        Customer c = customers.findById(customerId).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("exportedAt", LocalDateTime.now());
        m.put("account", c);
        m.put("orders", orders.findByCustomerIdOrderByCreatedAtDesc(customerId));
        m.put("returns", returns.findByCustomerIdOrderByCreatedAtDesc(customerId));
        m.put("complaints", complaints.findByCustomerIdOrderByCreatedAtDesc(customerId));
        audit.info("DATA_EXPORTED", customerId, null);
        return m;
    }

    public Customer requestDeletion(String customerId, boolean cancel) {
        Customer c = customers.findById(customerId).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        c.setDeletionRequestedAt(cancel ? null : LocalDateTime.now());
        audit.info(cancel ? "DELETION_CANCELLED" : "DELETION_REQUESTED", customerId, null);
        return customers.save(c);
    }

    /**
     * Erases an account: the customer record is deleted; orders are kept for tax records but their
     * personal details are replaced. Refused while an order is still in progress.
     */
    public void erase(String customerId, String by) {
        Customer c = customers.findById(customerId).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        boolean active = orders.findByCustomerIdOrderByCreatedAtDesc(customerId).stream()
                .anyMatch(o -> !Set.of("DELIVERED", "PICKED_UP", "CANCELLED").contains(o.getStatus()));
        if (active) throw new IllegalArgumentException("This customer has an order in progress; erase after it is completed");
        for (Order o : orders.findByCustomerIdOrderByCreatedAtDesc(customerId)) anonymise(o);
        complaints.findByCustomerIdOrderByCreatedAtDesc(customerId).forEach(x -> {
            x.setName("Deleted user"); x.setEmail("deleted@invalid"); x.setPhone(null); x.setCustomerId(null);
            complaints.save(x);
        });
        customers.delete(c);
        audit.recordAs("INFO", by, "CUSTOMER_ERASED", "Customer " + customerId);
    }

    private void anonymise(Order o) {
        o.setCustomerName("Deleted user");
        o.setCustomerEmail(null);
        o.setCustomerPhone(null);
        if (o.getShippingAddress() != null) {
            Customer.Address a = new Customer.Address();
            a.setCity(o.getShippingAddress().getCity());   // city/state/PIN kept for GST place-of-supply
            a.setState(o.getShippingAddress().getState());
            a.setPincode(o.getShippingAddress().getPincode());
            o.setShippingAddress(a);
        }
        o.setCustomerNote(null);
        o.setAnonymised(true);
        orders.save(o);
    }

    /** Daily retention run (03:30 server time). Also callable by the owner from the admin. */
    @Scheduled(cron = "0 30 3 * * *")
    public Map<String, Integer> runRetention() {
        BusinessInfo b = legal.info();
        int erased = 0, anonymised = 0;
        LocalDateTime graceCutoff = LocalDateTime.now().minusDays(Optional.ofNullable(b.getDeletionGraceDays()).orElse(15));
        for (Customer c : customers.findByDeletionRequestedAtBefore(graceCutoff)) {
            try { erase(c.getId(), "system"); erased++; }
            catch (IllegalArgumentException e) { log.info("Deletion of {} postponed: {}", c.getId(), e.getMessage()); }
        }
        LocalDateTime orderCutoff = LocalDateTime.now().minusDays(Optional.ofNullable(b.getOrderRetentionDays()).orElse(2920));
        for (Order o : orders.findByAnonymisedFalseAndCreatedAtBefore(orderCutoff)) { anonymise(o); anonymised++; }
        LocalDateTime auditCutoff = LocalDateTime.now().minusDays(Optional.ofNullable(b.getAuditRetentionDays()).orElse(365));
        auditLogs.deleteByAtBefore(auditCutoff);
        audit.recordAs("INFO", "system", "RETENTION_RUN", "erased=" + erased + " anonymised=" + anonymised);
        return Map.of("accountsErased", erased, "ordersAnonymised", anonymised);
    }
}
