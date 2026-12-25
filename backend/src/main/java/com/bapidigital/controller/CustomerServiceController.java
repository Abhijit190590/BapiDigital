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
    private final com.bapidigital.service.RateGuard guard;

    public CustomerServiceController(ReturnService returns, ComplaintService complaints, PrivacyService privacy, com.bapidigital.service.RateGuard guard) {
        this.guard = guard;
        this.returns = returns;
        this.complaints = complaints;
        this.privacy = privacy;
    }

    @PostMapping("/api/customer/returns")
    public ReturnRequest createReturn(@RequestBody ReturnService.CreateRequest r, Principal p) {
        return forCustomer(returns.create(p.getName(), r));
    }

    @GetMapping("/api/customer/returns")
    public List<ReturnRequest> myReturns(Principal p) {
        return returns.forCustomer(p.getName()).stream().map(CustomerServiceController::forCustomer).toList();
    }

    /** Staff usernames are half of a staff login, so customers do not get them. */
    private static ReturnRequest forCustomer(ReturnRequest r) {
        com.bapidigital.service.OrderService.hideStaff(r.getHistory());
        return r;
    }

    /** Public: anyone can file a grievance. A logged-in customer's id is attached. */
    @PostMapping("/api/complaints")
    public Complaint file(@RequestBody ComplaintService.CreateRequest r, Authentication auth) {
        guard.check("complaint", 5, 100);
        boolean customer = auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_CUSTOMER"));
        return complaints.create(r, customer ? auth.getName() : null);
    }

    @PostMapping("/api/complaints/track")
    public Complaint track(@RequestBody Map<String, String> b) {
        guard.check("track", 30, 300);
        return complaints.track(b.get("ticket"), b.get("email"));
    }

    @GetMapping("/api/customer/complaints")
    public List<Complaint> myComplaints(Principal p) { return complaints.forCustomer(p.getName()); }

    @PostMapping("/api/customer/delete-request")
    public Customer deleteRequest(@RequestBody(required = false) Map<String, Object> b, Principal p) {
        return privacy.requestDeletion(p.getName(), b != null && Boolean.TRUE.equals(b.get("cancel")));
    }
}
