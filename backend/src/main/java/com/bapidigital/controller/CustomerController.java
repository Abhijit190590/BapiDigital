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

    public CustomerController(CustomerService service) {
        this.service = service;
    }

    public record RegisterRequest(String name, String email, String phone, String password,
                                  boolean acceptTerms, boolean marketingOptIn,
                                  Integer termsVersion, Integer privacyVersion) {}

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest r) {
        return ResponseEntity.ok(service.register(r.name(), r.email(), r.phone(), r.password(),
                r.acceptTerms(), r.marketingOptIn(), r.termsVersion(), r.privacyVersion()));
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
        return service.setConsent(p.getName(), String.valueOf(body.get("type")), Boolean.TRUE.equals(body.get("granted")));
    }

    @PostMapping("/accept-policy")
    public Customer acceptPolicy(@RequestBody Map<String, Object> body, Principal p) {
        Object v = body.get("version");
        if (!(v instanceof Number n)) throw new IllegalArgumentException("Policy version is required");
        return service.acceptPolicy(p.getName(), String.valueOf(body.get("type")), n.intValue());
    }
}
