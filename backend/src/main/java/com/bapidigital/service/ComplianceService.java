package com.bapidigital.service;

import com.bapidigital.model.*;
import com.bapidigital.repository.*;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

/** Security monitoring numbers and the compliance report for the admin dashboard. */
@Service
public class ComplianceService {

    private final AuditLogRepository audit;
    private final OrderRepository orders;
    private final ReturnRequestRepository returns;
    private final ComplaintRepository complaints;
    private final CustomerRepository customers;
    private final ProductRepository products;
    private final LegalService legal;
    private final RazorpayClient razorpay;

    public ComplianceService(AuditLogRepository audit, OrderRepository orders, ReturnRequestRepository returns,
                             ComplaintRepository complaints, CustomerRepository customers, ProductRepository products,
                             LegalService legal, RazorpayClient razorpay) {
        this.audit = audit; this.orders = orders; this.returns = returns; this.complaints = complaints;
        this.customers = customers; this.products = products; this.legal = legal; this.razorpay = razorpay;
    }

    public Map<String, Object> security() {
        LocalDateTime day = LocalDateTime.now().minusDays(1), week = LocalDateTime.now().minusDays(7);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("failedStaffLogins24h", audit.countByActionAndAtAfter("STAFF_LOGIN_FAILED", day));
        m.put("failedCustomerLogins24h", audit.countByActionAndAtAfter("CUSTOMER_LOGIN_FAILED", day));
        m.put("lockouts24h", audit.countByActionAndAtAfter("LOGIN_BLOCKED_LOCKOUT", day));
        m.put("warnings7d", audit.countBySeverityAndAtAfter("WARN", week));
        m.put("denied7d", audit.countByActionAndAtAfter("ACCESS_DENIED", week));
        m.put("alerts7d", audit.countBySeverityAndAtAfter("ALERT", week));
        m.put("recentAlerts", audit.findBySeverityInOrderByAtDesc(List.of("WARN", "ALERT"),
                org.springframework.data.domain.PageRequest.of(0, 20)).getContent());
        return m;
    }

    /** Checklist of legal set-up items plus counts for the last 30 days. */
    public Map<String, Object> report() {
        BusinessInfo b = legal.info();
        Map<String, Boolean> checks = new LinkedHashMap<>();
        checks.put("Legal business name", notBlank(b.getLegalName()));
        checks.put("Registered address", notBlank(b.getRegisteredAddress()));
        checks.put("Contact email and phone", notBlank(b.getEmail()) && notBlank(b.getPhone()));
        checks.put("GSTIN", notBlank(b.getGstin()));
        checks.put("Grievance officer name and contact", notBlank(b.getGrievanceOfficerName())
                && (notBlank(b.getGrievanceOfficerEmail()) || notBlank(b.getGrievanceOfficerPhone())));
        checks.put("Data-protection contact", !legal.dataContact().isEmpty());
        for (String t : PolicyDocument.TYPES) checks.put("Published policy: " + t, legal.current(t).isPresent());
        checks.put("Online payments configured", razorpay.configured());
        checks.put("Live (not test) payment keys", razorpay.configured() && !razorpay.testMode());
        long missingDisclosures = products.findAll().stream().filter(p -> !Boolean.TRUE.equals(p.getHidden()))
                .filter(p -> !notBlank(p.getCountryOfOrigin()) || !notBlank(p.getManufacturer())).count();
        checks.put("All visible products have origin and manufacturer", missingDisclosures == 0);

        LocalDateTime from = LocalDateTime.now().minusDays(30);
        List<Order> recent = orders.findByCreatedAtBetween(from, LocalDateTime.now());
        List<Complaint> comp = complaints.findByCreatedAtBetween(from, LocalDateTime.now());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("checks", checks);
        m.put("productsMissingDisclosures", missingDisclosures);
        m.put("orders30d", recent.size());
        m.put("cancelled30d", recent.stream().filter(o -> "CANCELLED".equals(o.getStatus())).count());
        m.put("revenue30d", OrderService.round(recent.stream().filter(o -> "PAID".equals(o.getPaymentStatus())
                || "PARTIALLY_REFUNDED".equals(o.getPaymentStatus())).mapToDouble(o -> o.getTotal() - o.getRefundedAmount()).sum()));
        m.put("refunded30d", OrderService.round(recent.stream().mapToDouble(Order::getRefundedAmount).sum()));
        m.put("returnsPending", returns.countByStatus("REQUESTED"));
        m.put("complaints30d", comp.size());
        m.put("complaintsAckedIn48h", comp.stream().filter(c -> c.getAcknowledgedAt() != null
                && !c.getAcknowledgedAt().isAfter(c.getCreatedAt().plusHours(48))).count());
        m.put("complaintsOpen", complaints.countByStatusIn(List.of("OPEN", "ACKNOWLEDGED", "IN_PROGRESS")));
        m.put("customers", customers.count());
        m.put("deletionRequestsPending", customers.findByDeletionRequestedAtNotNull().size());
        m.put("generatedAt", LocalDateTime.now());
        return m;
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
