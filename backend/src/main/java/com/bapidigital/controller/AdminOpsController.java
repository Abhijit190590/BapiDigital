package com.bapidigital.controller;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.*;
import com.bapidigital.repository.AuditLogRepository;
import com.bapidigital.repository.CustomerRepository;
import com.bapidigital.repository.OrderRepository;
import com.bapidigital.service.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.*;

/** Staff operations. Base access: any staff (SecurityConfig); stricter roles are marked per endpoint. */
@RestController
@RequestMapping("/api/admin")
public class AdminOpsController {

    private final OrderService orders;
    private final ReturnService returns;
    private final ComplaintService complaints;
    private final StaffService staff;
    private final PrivacyService privacy;
    private final com.bapidigital.service.DpdpService dpdp;
    private final ComplianceService compliance;
    private final CustomerRepository customerRepo;
    private final OrderRepository orderRepo;
    private final AuditLogRepository auditRepo;
    private final AuditService audit;

    public AdminOpsController(OrderService orders, ReturnService returns, ComplaintService complaints, StaffService staff,
                              PrivacyService privacy, com.bapidigital.service.DpdpService dpdp, ComplianceService compliance, CustomerRepository customerRepo,
                              OrderRepository orderRepo, AuditLogRepository auditRepo, AuditService audit) {
        this.orders = orders; this.returns = returns; this.complaints = complaints; this.staff = staff;
        this.privacy = privacy; this.dpdp = dpdp; this.compliance = compliance; this.customerRepo = customerRepo;
        this.orderRepo = orderRepo; this.auditRepo = auditRepo; this.audit = audit;
    }

    // ---------- Orders ----------
    @GetMapping("/orders")
    public Page<Order> orders(@RequestParam(required = false) String status,
                              @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        // Phone numbers are masked in lists; opening an order shows them and is recorded
        return orders.list(status, page, size).map(o -> {
            PrivacyService.hideClosed(o);
            o.setCustomerPhone(PrivacyService.maskPhone(o.getCustomerPhone()));
            o.setCustomerEmail(PrivacyService.maskEmail(o.getCustomerEmail()));
            o.setShippingAddress(null);
            return o;
        });
    }

    @GetMapping("/orders/{number}")
    public Order order(@PathVariable String number) {
        audit.info("ORDER_VIEWED", number, null);
        return PrivacyService.hideClosed(orders.get(number));
    }

    @PutMapping("/orders/{number}/status")
    public Order status(@PathVariable String number, @RequestBody Map<String, String> b, org.springframework.security.core.Authentication p) {
        // Cancelling a paid order sends money back, so support staff ask a manager
        if ("CANCELLED".equals(b.get("status")) && orders.get(number).getRazorpayPaymentId() != null
                && p.getAuthorities().stream().anyMatch(a -> "ROLE_SUPPORT".equals(a.getAuthority())))
            throw ApiException.forbidden("This order is paid. Ask a manager or the owner to cancel it.");
        return orders.updateStatus(number, b.get("status"), b.get("note"), b.get("courier"), b.get("trackingNumber"), p.getName());
    }

    /** Tries a refund again that Razorpay refused or did not answer. */
    @PostMapping("/orders/{number}/retry-refund")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public Order retryRefund(@PathVariable String number) {
        audit.warn("REFUND_RETRIED", number, null);
        return PrivacyService.hideClosed(orders.retryRefunds(number));
    }

    // ---------- Returns ----------
    @GetMapping("/returns")
    public List<ReturnRequest> returns() { return returns.all(); }

    @PutMapping("/returns/{number}")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public ReturnRequest updateReturn(@PathVariable String number, @RequestBody Map<String, Object> b, Principal p) {
        Object amt = b.get("refundAmount");
        if (amt != null && !(amt instanceof Number)) throw new IllegalArgumentException("The refund amount must be a number");
        return returns.update(number, ApiException.text(b, "status"), ApiException.text(b, "note"),
                amt instanceof Number n ? n.doubleValue() : null, p.getName());
    }

    // ---------- Complaints ----------
    @GetMapping("/complaints")
    public List<Complaint> complaints() {
        return complaints.all().stream().map(AdminOpsController::masked).toList();
    }

    private static Complaint masked(Complaint c) {
        boolean hide = c.isRestricted() && !c.isAnonymised();
        if (hide) c.setName("Closed account");
        c.setEmail(hide ? "" : PrivacyService.maskEmail(c.getEmail()));
        c.setPhone(hide ? null : PrivacyService.maskPhone(c.getPhone()));
        return c;
    }

    @GetMapping("/complaints/{ticket}/contact")
    public Map<String, Object> complaintContact(@PathVariable String ticket) {
        Complaint c = complaints.byTicket(ticket);
        if (c.isRestricted()) throw new IllegalArgumentException("This customer closed the account");
        audit.info("COMPLAINT_CONTACT_VIEWED", ticket, null);
        return contact(c.getEmail(), c.getPhone());
    }

    private static Map<String, Object> contact(String email, String phone) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("email", email); m.put("phone", phone);
        return m;
    }

    @PutMapping("/complaints/{ticket}")
    public Complaint respond(@PathVariable String ticket, @RequestBody Map<String, Object> b, Principal p) {
        return masked(complaints.respond(ticket, ApiException.text(b, "status"), ApiException.text(b, "message"),
                Boolean.TRUE.equals(b.get("internal")), ApiException.text(b, "assignedTo"), p.getName()));
    }

    // ---------- Customers ----------
    @GetMapping("/customers")
    public List<Map<String, Object>> customers(@RequestParam(required = false) String q) {
        String s = q == null ? "" : q.trim().toLowerCase();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Customer c : customerRepo.findAll()) {
            if (!s.isEmpty() && !(c.getEmail().contains(s) || (c.getName() != null && c.getName().toLowerCase().contains(s))
                    || (c.getPhone() != null && c.getPhone().contains(s)))) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId()); m.put("name", c.getName()); m.put("email", PrivacyService.maskEmail(c.getEmail())); m.put("phone", PrivacyService.maskPhone(c.getPhone()));
            m.put("active", c.isActive()); m.put("createdAt", c.getCreatedAt()); m.put("lastLoginAt", c.getLastLoginAt());
            m.put("marketingOptIn", c.isMarketingOptIn()); m.put("deletionRequestedAt", c.getDeletionRequestedAt());
            m.put("orders", orderRepo.countByCustomerId(c.getId()));
            out.add(m);
        }
        out.sort(Comparator.comparing(m -> String.valueOf(m.get("createdAt")), Comparator.reverseOrder()));
        return out;
    }

    @GetMapping("/customers/{id}/contact")
    public Map<String, Object> customerContact(@PathVariable String id) {
        Customer c = customerRepo.findById(id).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        audit.info("CUSTOMER_CONTACT_VIEWED", id, null);
        return contact(c.getEmail(), c.getPhone());
    }

    @GetMapping("/customers/{id}")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public Map<String, Object> customer(@PathVariable String id) {
        audit.info("CUSTOMER_VIEWED", id, null);
        return dpdp.export(id);
    }

    @PutMapping("/customers/{id}/status")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public Map<String, Object> block(@PathVariable String id, @RequestBody Map<String, Object> b) {
        Customer c = customerRepo.findById(id).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        c.setActive(Boolean.TRUE.equals(b.get("active")));
        c.setTokenVersion(c.getTokenVersion() + 1);
        customerRepo.save(c);
        audit.warn(c.isActive() ? "CUSTOMER_UNBLOCKED" : "CUSTOMER_BLOCKED", id, ApiException.text(b, "reason"));
        return Map.of("id", id, "active", c.isActive());
    }

    @DeleteMapping("/customers/{id}")
    @PreAuthorize("hasRole('OWNER')")
    public Map<String, Object> erase(@PathVariable String id, Principal p) {
        return Map.of("eraseAfter", privacy.close(id, "CLOSED_BY_STORE", p.getName()).getEraseAfter());
    }

    // ---------- Staff (OWNER only via SecurityConfig) ----------
    @GetMapping("/staff")
    public List<AdminUser> staffList() { return staff.all(); }

    @PostMapping("/staff")
    public AdminUser createStaff(@RequestBody Map<String, String> b) {
        return staff.create(b.get("username"), b.get("name"), b.get("role"), b.get("password"));
    }

    @PutMapping("/staff/{id}")
    public AdminUser updateStaff(@PathVariable String id, @RequestBody Map<String, Object> b, Principal p) {
        Object active = b.get("active");
        return staff.update(id, ApiException.text(b, "role"), active instanceof Boolean x ? x : null, ApiException.text(b, "password"), p.getName());
    }

    @DeleteMapping("/staff/{id}")
    public Map<String, String> deleteStaff(@PathVariable String id, Principal p) {
        staff.delete(id, p.getName());
        return Map.of("message", "Account deleted");
    }

    // ---------- Monitoring & compliance ----------
    @GetMapping("/security")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public Map<String, Object> security() { return compliance.security(); }

    @GetMapping("/compliance")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public Map<String, Object> report() {
        Map<String, Object> m = new LinkedHashMap<>(compliance.report());
        m.put("complaintSla", complaints.slaStats());
        return m;
    }

    @GetMapping("/audit")
    public Page<AuditLog> auditLog(@RequestParam(defaultValue = "0") int page, @RequestParam(required = false) String severity) {
        var p = PageRequest.of(Math.max(0, page), 100);
        return severity == null || severity.isBlank() ? auditRepo.findAllByOrderByAtDesc(p)
                : auditRepo.findBySeverityInOrderByAtDesc(List.of(severity), p);
    }

    @PostMapping("/retention/run")
    public Map<String, Integer> retention() { return privacy.runRetention(); }

    /** Incident response: record a security incident with the steps taken. */
    @PostMapping("/audit/incident")
    public Map<String, String> incident(@RequestBody Map<String, String> b) {
        String summary = b.get("summary");
        if (summary == null || summary.isBlank()) throw new IllegalArgumentException("Describe the incident");
        audit.alert("INCIDENT_REPORTED", null, summary + (b.get("actions") == null ? "" : " | Actions: " + b.get("actions")));
        return Map.of("message", "Incident recorded");
    }
}
