package com.bapidigital.controller;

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
    private final ComplianceService compliance;
    private final CustomerRepository customerRepo;
    private final OrderRepository orderRepo;
    private final AuditLogRepository auditRepo;
    private final AuditService audit;

    public AdminOpsController(OrderService orders, ReturnService returns, ComplaintService complaints, StaffService staff,
                              PrivacyService privacy, ComplianceService compliance, CustomerRepository customerRepo,
                              OrderRepository orderRepo, AuditLogRepository auditRepo, AuditService audit) {
        this.orders = orders; this.returns = returns; this.complaints = complaints; this.staff = staff;
        this.privacy = privacy; this.compliance = compliance; this.customerRepo = customerRepo;
        this.orderRepo = orderRepo; this.auditRepo = auditRepo; this.audit = audit;
    }

    // ---------- Orders ----------
    @GetMapping("/orders")
    public Page<Order> orders(@RequestParam(required = false) String status,
                              @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return orders.list(status, page, size);
    }

    @GetMapping("/orders/{number}")
    public Order order(@PathVariable String number) { return orders.get(number); }

    @PutMapping("/orders/{number}/status")
    public Order status(@PathVariable String number, @RequestBody Map<String, String> b, Principal p) {
        return orders.updateStatus(number, b.get("status"), b.get("note"), b.get("courier"), b.get("trackingNumber"), p.getName());
    }

    // ---------- Returns ----------
    @GetMapping("/returns")
    public List<ReturnRequest> returns() { return returns.all(); }

    @PutMapping("/returns/{number}")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public ReturnRequest updateReturn(@PathVariable String number, @RequestBody Map<String, Object> b, Principal p) {
        Object amt = b.get("refundAmount");
        return returns.update(number, (String) b.get("status"), (String) b.get("note"),
                amt instanceof Number n ? n.doubleValue() : null, p.getName());
    }

    // ---------- Complaints ----------
    @GetMapping("/complaints")
    public List<Complaint> complaints() { return complaints.all(); }

    @PutMapping("/complaints/{ticket}")
    public Complaint respond(@PathVariable String ticket, @RequestBody Map<String, Object> b, Principal p) {
        return complaints.respond(ticket, (String) b.get("status"), (String) b.get("message"),
                Boolean.TRUE.equals(b.get("internal")), (String) b.get("assignedTo"), p.getName());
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
            m.put("id", c.getId()); m.put("name", c.getName()); m.put("email", c.getEmail()); m.put("phone", c.getPhone());
            m.put("active", c.isActive()); m.put("createdAt", c.getCreatedAt()); m.put("lastLoginAt", c.getLastLoginAt());
            m.put("marketingOptIn", c.isMarketingOptIn()); m.put("deletionRequestedAt", c.getDeletionRequestedAt());
            m.put("orders", orderRepo.findByCustomerIdOrderByCreatedAtDesc(c.getId()).size());
            out.add(m);
        }
        out.sort(Comparator.comparing(m -> String.valueOf(m.get("createdAt")), Comparator.reverseOrder()));
        return out;
    }

    @GetMapping("/customers/{id}")
    public Map<String, Object> customer(@PathVariable String id) {
        audit.info("CUSTOMER_VIEWED", id, null);
        return privacy.export(id);
    }

    @PutMapping("/customers/{id}/status")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public Map<String, Object> block(@PathVariable String id, @RequestBody Map<String, Object> b) {
        Customer c = customerRepo.findById(id).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        c.setActive(Boolean.TRUE.equals(b.get("active")));
        c.setTokenVersion(c.getTokenVersion() + 1);
        customerRepo.save(c);
        audit.warn(c.isActive() ? "CUSTOMER_UNBLOCKED" : "CUSTOMER_BLOCKED", id, (String) b.get("reason"));
        return Map.of("id", id, "active", c.isActive());
    }

    @DeleteMapping("/customers/{id}")
    @PreAuthorize("hasRole('OWNER')")
    public Map<String, String> erase(@PathVariable String id, Principal p) {
        privacy.erase(id, p.getName());
        return Map.of("message", "Customer data erased");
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
        return staff.update(id, (String) b.get("role"), active instanceof Boolean x ? x : null, (String) b.get("password"), p.getName());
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
