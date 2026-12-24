package com.bapidigital.controller;

import com.bapidigital.model.Customer;
import com.bapidigital.service.CustomerService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.Map;

/** Customer account: register, login, profile, password, consents. */
@RestController
@RequestMapping("/api/customer")
public class CustomerController {

    private final CustomerService service;
    private final com.bapidigital.service.RateGuard guard;

    public CustomerController(CustomerService service, com.bapidigital.service.RateGuard guard) {
        this.guard = guard;
        this.service = service;
    }

    public record RegisterRequest(String name, String email, String phone, String password,
                                  boolean acceptTerms, boolean dataConsent, boolean adult, boolean marketingOptIn, String language) {}

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest r) {
        guard.check("register", 10, 100);
        return ResponseEntity.ok(service.register(r.name(), r.email(), r.phone(), r.password(),
                r.acceptTerms(), r.dataConsent(), r.adult(), r.marketingOptIn(), r.language()));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body) {
        String email = body.get("email"), password = body.get("password");
        if (email == null || email.isBlank() || password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Email and password are required");
        }
        return ResponseEntity.ok(service.login(email, password));
    }

    @GetMapping("/me")
    public Customer me(Principal p) {
        return service.get(p.getName());
    }

    @GetMapping("/pending-policies")
    public List<Map<String, Object>> pending(Principal p) {
        return service.pendingPolicies(p.getName());
    }

    public record ProfileRequest(String name, String phone, List<Customer.Address> addresses) {}

    @PutMapping("/me")
    public Customer update(@RequestBody ProfileRequest r, Principal p) {
        return service.updateProfile(p.getName(), r.name(), r.phone(), r.addresses());
    }

    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@RequestBody Map<String, String> body, Principal p) {
        return ResponseEntity.ok(service.changePassword(p.getName(), body.get("oldPassword"), body.get("newPassword")));
    }

    @PostMapping("/logout-all")
    public ResponseEntity<?> logoutAll(Principal p) {
        service.logoutEverywhere(p.getName());
        return ResponseEntity.ok(Map.of("message", "Signed out on all devices"));
    }

    @PutMapping("/consents")
    public Customer consent(@RequestBody Map<String, Object> body, Principal p) {
        return service.setConsent(p.getName(), String.valueOf(body.get("type")), Boolean.TRUE.equals(body.get("granted")),
                body.get("language") == null ? null : String.valueOf(body.get("language")));
    }

    @PostMapping("/change-email")
    public Customer changeEmail(@RequestBody Map<String, String> body, Principal p) {
        return service.changeEmail(p.getName(), body.get("password"), body.get("email"));
    }

    /** Right to nominate. An empty name removes the nominee. */
    @PutMapping("/nominee")
    public Customer nominee(@RequestBody Customer.Nominee n, Principal p) {
        return service.setNominee(p.getName(), n);
    }

    @PostMapping("/accept-policy")
    public Customer acceptPolicy(@RequestBody Map<String, Object> body, Principal p) {
        Object v = body.get("version");
        if (!(v instanceof Number n)) throw new IllegalArgumentException("Policy version is required");
        return service.acceptPolicy(p.getName(), String.valueOf(body.get("type")), n.intValue());
    }
}
