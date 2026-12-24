package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.AdminUser;
import com.bapidigital.repository.AdminUserRepository;
import com.bapidigital.security.JwtTokenProvider;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

/** Staff login and password management. */
@Service
public class AuthService {

    private final AdminUserRepository repo;
    private final PasswordEncoder encoder;
    private final JwtTokenProvider jwt;
    private final LoginAttemptService attempts;
    private final AuditService audit;
    private final String nobody;

    public AuthService(AdminUserRepository repo, PasswordEncoder encoder, JwtTokenProvider jwt,
                       LoginAttemptService attempts, AuditService audit) {
        this.repo = repo;
        this.encoder = encoder;
        this.nobody = encoder.encode(java.util.UUID.randomUUID().toString());
        this.jwt = jwt;
        this.attempts = attempts;
        this.audit = audit;
    }

    public Map<String, String> login(String username, String password) {
        String key = "staff:" + username;
        attempts.checkAllowed(key);
        AdminUser user = repo.findByUsername(username).orElse(null);
        // An unknown name is checked against a dummy so that it takes just as long
        if (!encoder.matches(password, user == null ? nobody : user.getPassword()) || user == null) {
            attempts.failed(key, "STAFF");
            throw ApiException.unauthorized("Invalid username or password");
        }
        if (!user.isActive()) {
            audit.recordAs("WARN", username, "STAFF_LOGIN_DISABLED", "Disabled staff account tried to log in");
            throw ApiException.forbidden("This account has been disabled");
        }
        attempts.succeeded(key);
        user.setLastLoginAt(LocalDateTime.now());
        repo.save(user);
        audit.recordAs("INFO", username, "STAFF_LOGIN", "Role " + user.getRole());
        return Map.of(
                "token", jwt.generateToken(user.getUsername(), user.getRole(), JwtTokenProvider.STAFF, user.getTokenVersion()),
                "username", user.getUsername(),
                "role", user.getRole());
    }

    /** Changes the password and signs the account out on every device; returns a fresh token. */
    public Map<String, String> changePassword(String username, String oldPassword, String newPassword) {
        AdminUser user = repo.findByUsername(username).orElseThrow(() -> ApiException.unauthorized("Not authenticated"));
        attempts.checkConfirm("staff:" + username);
        if (!encoder.matches(oldPassword, user.getPassword())) {
            attempts.confirmFailed("staff:" + username);
            audit.warn("STAFF_PASSWORD_CHANGE_FAILED", user.getId(), "Wrong current password");
            throw new IllegalArgumentException("Current password is incorrect");
        }
        PasswordPolicy.checkStaff(newPassword);
        if (newPassword.equals(oldPassword)) throw new IllegalArgumentException("Choose a password you have not used here before");
        user.setPassword(encoder.encode(newPassword));
        user.setTokenVersion(user.getTokenVersion() + 1);
        repo.save(user);
        audit.info("STAFF_PASSWORD_CHANGED", user.getId(), null);
        return Map.of("message", "Password changed successfully",
                "token", jwt.generateToken(user.getUsername(), user.getRole(), JwtTokenProvider.STAFF, user.getTokenVersion()));
    }

    public AdminUser me(String username) {
        return repo.findByUsername(username).orElseThrow(() -> ApiException.unauthorized("Not authenticated"));
    }
}
