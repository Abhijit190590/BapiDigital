package com.bapidigital.controller;

import com.bapidigital.model.Complaint;
import com.bapidigital.model.Customer;
import com.bapidigital.model.ReturnRequest;
import com.bapidigital.service.ComplaintService;
import com.bapidigital.service.PrivacyService;
import com.bapidigital.service.ReturnService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.Map;

/** Customer-facing returns, complaints (grievances) and privacy rights. */
@RestController
public class CustomerServiceController {

    private final ReturnService returns;
    private final ComplaintService complaints;
    private final PrivacyService privacy;

    public CustomerServiceController(ReturnService returns, ComplaintService complaints, PrivacyService privacy) {
        this.returns = returns;
        this.complaints = complaints;
        this.privacy = privacy;
    }

    @PostMapping("/api/customer/returns")
    public ReturnRequest createReturn(@RequestBody ReturnService.CreateRequest r, Principal p) {
        return returns.create(p.getName(), r);
    }

    @GetMapping("/api/customer/returns")
    public List<ReturnRequest> myReturns(Principal p) { return returns.forCustomer(p.getName()); }

    /** Public: anyone can file a grievance. A logged-in customer's id is attached. */
    @PostMapping("/api/complaints")
    public Complaint file(@RequestBody ComplaintService.CreateRequest r, Authentication auth) {
        boolean customer = auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_CUSTOMER"));
        return complaints.create(r, customer ? auth.getName() : null);
    }

    @PostMapping("/api/complaints/track")
    public Complaint track(@RequestBody Map<String, String> b) { return complaints.track(b.get("ticket"), b.get("email")); }

    @GetMapping("/api/customer/complaints")
    public List<Complaint> myComplaints(Principal p) { return complaints.forCustomer(p.getName()); }

    @GetMapping("/api/customer/data-export")
    public Map<String, Object> export(Principal p) { return privacy.export(p.getName()); }

    @PostMapping("/api/customer/delete-request")
    public Customer deleteRequest(@RequestBody(required = false) Map<String, Object> b, Principal p) {
        return privacy.requestDeletion(p.getName(), b != null && Boolean.TRUE.equals(b.get("cancel")));
    }
}
