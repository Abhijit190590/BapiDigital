package com.bapidigital.service;

import com.bapidigital.model.*;
import com.bapidigital.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Rights under the DPDP Act 2023: access (export) and erasure (deletion request), plus the retention job.
 * Erasure has two steps. The account is closed: nobody can sign in and staff no longer see the person's details.
 * One year after the last activity (rule 8(3) of the DPDP Rules 2025) the details are erased for good.
 */
@Service
public class PrivacyService {

    /** Rule 8(3): personal data and logs are kept at least this long after they were last used. */
    static final int MIN_KEEP_DAYS = 365;
    /** Invoices of this value or more must show the buyer's name and address (CGST Rules, rule 46). */
    private static final double INVOICE_NEEDS_NAME = 50_000;
    private static final Logger log = LoggerFactory.getLogger(PrivacyService.class);
    private final CustomerRepository customers;
    private final OrderRepository orders;
    private final ReturnRequestRepository returns;
    private final ComplaintRepository complaints;
    private final AuditLogRepository auditLogs;
    private final ClosedAccountRepository closedAccounts;
    private final LegalService legal;
    private final AuditService audit;

    public PrivacyService(CustomerRepository customers, OrderRepository orders, ReturnRequestRepository returns,
                          ComplaintRepository complaints, AuditLogRepository auditLogs, ClosedAccountRepository closedAccounts,
                          LegalService legal, AuditService audit) {
        this.customers = customers;
        this.orders = orders;
        this.returns = returns;
        this.complaints = complaints;
        this.auditLogs = auditLogs;
        this.closedAccounts = closedAccounts;
        this.legal = legal;
        this.audit = audit;
    }

    /** Everything stored about the customer, as JSON-ready data. */
    public Map<String, Object> export(String customerId) {
        Customer c = customers.findById(customerId).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("exportedAt", LocalDateTime.now());
        m.put("account", c);
        // Copies for the reply only: staff names and internal notes are not the customer's data
        List<Order> o = orders.findByCustomerIdOrderByCreatedAtDesc(customerId);
        o.forEach(x -> OrderService.hideStaff(x.getHistory()));
        m.put("orders", o);
        List<ReturnRequest> r = returns.findByCustomerIdOrderByCreatedAtDesc(customerId);
        r.forEach(x -> OrderService.hideStaff(x.getHistory()));
        if (!r.isEmpty()) m.put("returns", r); // from before returns were removed
        List<Complaint> k = complaints.findByCustomerIdOrderByCreatedAtDesc(customerId);
        k.forEach(ComplaintService::forPublic);
        m.put("complaints", k);
        audit.info("DATA_EXPORTED", customerId, null);
        return m;
    }

    public Customer requestDeletion(String customerId, boolean cancel) {
        Customer c = customers.findById(customerId).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        c.setDeletionRequestedAt(cancel ? null : LocalDateTime.now());
        if (cancel && CustomerService.dataWithdrawn(c)) c.getConsents().add(CustomerService.noticeConsent(true, null));
        audit.info(cancel ? "DELETION_CANCELLED" : "DELETION_REQUESTED", customerId, null);
        return customers.save(c);
    }

    static LocalDateTime lastSeen(Customer c) { return c.getLastLoginAt() != null ? c.getLastLoginAt() : c.getCreatedAt(); }

    private static boolean finished(Order o) { return Set.of("DELIVERED", "PICKED_UP", "CANCELLED").contains(o.getStatus()); }

    /** Accounts nobody has used for the period set in Business & legal. */
    public List<Customer> inactive() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days(legal.info().getInactiveAccountDays(), 1095));
        return customers.findAll().stream().filter(c -> lastSeen(c) != null && lastSeen(c).isBefore(cutoff))
                .filter(c -> orders.findByCustomerIdOrderByCreatedAtDesc(c.getId()).stream()
                        .allMatch(o -> finished(o) && o.getUpdatedAt().isBefore(cutoff))).toList();
    }

    /** Closes an account and locks its data away until it may be erased. Refused while an order is in progress. */
    public ClosedAccount close(String customerId, String reason, String by) {
        Customer c = customers.findById(customerId).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        List<Order> theirs = orders.findByCustomerIdOrderByCreatedAtDesc(customerId);
        List<Complaint> complaintList = complaints.findByCustomerIdOrderByCreatedAtDesc(customerId);
        if (!theirs.stream().allMatch(PrivacyService::finished))
            throw new IllegalArgumentException("This customer has an order in progress; close the account after it is completed");
        LocalDateTime last = lastSeen(c) == null ? LocalDateTime.now() : lastSeen(c);
        for (Order o : theirs) if (o.getUpdatedAt() != null && o.getUpdatedAt().isAfter(last)) last = o.getUpdatedAt();
        for (Complaint x : complaintList) if (x.getCreatedAt().isAfter(last)) last = x.getCreatedAt();
        ClosedAccount a = new ClosedAccount();
        a.setId(customerId);
        a.setAccount(c);
        a.setClosedBy(by);
        a.setReason(reason);
        a.setEraseAfter(last.plusDays(MIN_KEEP_DAYS));
        closedAccounts.save(a);
        for (Order o : theirs) { o.setRestricted(true); orders.save(o); }
        for (Complaint x : complaintList) { x.setRestricted(true); complaints.save(x); }
        customers.delete(c); // sign-in stops at once; the email can be used for a new account
        audit.recordAs("INFO", by, "CUSTOMER_CLOSED", "Customer " + customerId + ", " + reason + ", erase after " + a.getEraseAfter().toLocalDate());
        return a;
    }

    /** Final erasure. Orders stay for the accounts without the person's details. */
    private void erase(ClosedAccount a) {
        for (Order o : orders.findByCustomerIdOrderByCreatedAtDesc(a.getId())) if (o.getTotal() < INVOICE_NEEDS_NAME) anonymise(o);
        complaints.findByCustomerIdOrderByCreatedAtDesc(a.getId()).forEach(this::anonymise);
        returns.findByCustomerIdOrderByCreatedAtDesc(a.getId()).forEach(r -> { r.setDetails(null); returns.save(r); });
        closedAccounts.delete(a);
        audit.recordAs("INFO", "system", "CUSTOMER_ERASED", "Customer " + a.getId());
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

    private void anonymise(Complaint c) {
        c.setName("Deleted user");
        c.setEmail("deleted@invalid");
        c.setPhone(null);
        c.setSubject("Removed");
        c.setMessage("Removed");
        c.getReplies().clear();
        c.setAnonymised(true);
        complaints.save(c);
    }

    // ---------- What staff see ----------

    /** Hides the details of a customer who closed the account. The copy is only for the reply; it is never saved. */
    public static Order hideClosed(Order o) {
        if (o.isRestricted() && !o.isAnonymised()) {
            o.setCustomerName("Closed account");
            o.setCustomerEmail(null);
            o.setCustomerPhone(null);
            o.setShippingAddress(null);
            o.setCustomerNote(null);
        }
        return o;
    }

    public static String maskEmail(String e) {
        int at = e == null ? -1 : e.indexOf('@');
        return at < 1 ? e : e.charAt(0) + "•••" + e.substring(at);
    }

    public static String maskPhone(String p) {
        return p == null || p.length() < 5 ? p : "•••••• " + p.substring(p.length() - 4);
    }

    private static int days(Integer v, int otherwise) { return Math.max(MIN_KEEP_DAYS, v == null ? otherwise : v); }

    /** Retention run, shortly after start and every 12 hours (free hosting sleeps, so a fixed hour could be missed). */
    @Scheduled(initialDelay = 300_000, fixedDelay = 43_200_000)
    public Map<String, Integer> runRetention() {
        BusinessInfo b = legal.info();
        LocalDateTime now = LocalDateTime.now();
        int closed = 0, erased = 0, anonymised = 0;
        LocalDateTime graceCutoff = now.minusDays(Optional.ofNullable(b.getDeletionGraceDays()).orElse(15));
        for (Customer c : customers.findByDeletionRequestedAtBefore(graceCutoff))
            closed += tryClose(c, CustomerService.dataWithdrawn(c) ? "CONSENT_WITHDRAWN" : "REQUESTED");
        // Unused accounts close only after staff sent the customer a notice at least 48 hours ago
        for (Customer c : inactive())
            if (c.getInactivityNoticeAt() != null && c.getInactivityNoticeAt().isBefore(now.minusHours(48))) closed += tryClose(c, "INACTIVE");
        for (ClosedAccount a : closedAccounts.findByEraseAfterBefore(now)) { erase(a); erased++; }
        for (Order o : orders.findByAnonymisedFalseAndCreatedAtBefore(now.minusDays(days(b.getOrderRetentionDays(), 2920)))) { anonymise(o); anonymised++; }
        LocalDateTime complaintCutoff = now.minusDays(days(b.getComplaintRetentionDays(), 1095));
        for (Complaint c : complaints.findAll())
            if (!c.isAnonymised() && c.getResolvedAt() != null && c.getResolvedAt().isBefore(complaintCutoff)) anonymise(c);
        auditLogs.deleteByAtBefore(now.minusDays(days(b.getAuditRetentionDays(), 365)));
        audit.recordAs("INFO", "system", "RETENTION_RUN", "closed=" + closed + " erased=" + erased + " anonymised=" + anonymised);
        return Map.of("accountsClosed", closed, "accountsErased", erased, "ordersAnonymised", anonymised);
    }

    private int tryClose(Customer c, String reason) {
        try { close(c.getId(), reason, "system"); return 1; }
        catch (IllegalArgumentException e) { log.info("Closing {} postponed: {}", c.getId(), e.getMessage()); return 0; }
    }
}
