package com.bapidigital.controller;

import com.bapidigital.model.AdminUser;
import com.bapidigital.service.AuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.Map;

/** Staff (admin dashboard) authentication. Customer accounts use /api/customer. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Username and password are required");
        }
        return ResponseEntity.ok(authService.login(username.trim(), password));
    }

    /** Current staff member: username, name and role (used by the dashboard to show or hide sections). */
    @GetMapping("/me")
    public ResponseEntity<?> me(Principal principal) {
        AdminUser u = authService.me(principal.getName());
        return ResponseEntity.ok(Map.of("username", u.getUsername(), "name", u.getName() == null ? "" : u.getName(),
                "role", u.getRole()));
    }

    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@RequestBody Map<String, String> body, Principal principal) {
        String oldPassword = body.get("oldPassword");
        String newPassword = body.get("newPassword");
        if (oldPassword == null || newPassword == null) {
            throw new IllegalArgumentException("Current and new password are required");
        }
        return ResponseEntity.ok(authService.changePassword(principal.getName(), oldPassword, newPassword));
    }
}
