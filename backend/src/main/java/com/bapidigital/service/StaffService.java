package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.AdminUser;
import com.bapidigital.repository.AdminUserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;

/** Staff accounts (owner only). At least one active OWNER must always remain. */
@Service
public class StaffService {

    private final AdminUserRepository repo;
    private final PasswordEncoder encoder;
    private final AuditService audit;

    public StaffService(AdminUserRepository repo, PasswordEncoder encoder, AuditService audit) {
        this.repo = repo;
        this.encoder = encoder;
        this.audit = audit;
    }

    public List<AdminUser> all() { return repo.findAll(); }

    public AdminUser create(String username, String name, String role, String password) {
        if (username == null || !username.matches("[a-zA-Z0-9._-]{3,40}"))
            throw new IllegalArgumentException("Username must be 3-40 letters, numbers, dots, dashes or underscores");
        if (!AdminUser.isValidRole(role)) throw new IllegalArgumentException("Role must be OWNER, MANAGER or SUPPORT");
        PasswordPolicy.checkStaff(password);
        if (repo.findByUsername(username).isPresent()) throw ApiException.conflict("That username is taken");
        AdminUser u = new AdminUser();
        u.setUsername(username);
        u.setName(name);
        u.setRole(role);
        u.setPassword(encoder.encode(password));
        u = repo.save(u);
        audit.info("STAFF_CREATED", u.getId(), username + " as " + role);
        return u;
    }

    /** Changes role / active flag / password. Every change signs that person out everywhere. */
    public AdminUser update(String id, String role, Boolean active, String newPassword, String actingUsername) {
        AdminUser u = repo.findById(id).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        boolean self = u.getUsername().equals(actingUsername);
        if (role != null) {
            if (!AdminUser.isValidRole(role)) throw new IllegalArgumentException("Role must be OWNER, MANAGER or SUPPORT");
            if (self && !role.equals(u.getRole())) throw new IllegalArgumentException("You cannot change your own role");
            u.setRole(role);
        }
        if (active != null) {
            if (self && !active) throw new IllegalArgumentException("You cannot disable your own account");
            u.setActive(active);
        }
        if (newPassword != null && !newPassword.isEmpty()) {
            PasswordPolicy.checkStaff(newPassword);
            u.setPassword(encoder.encode(newPassword));
        }
        boolean remainingOwner = repo.findAll().stream().anyMatch(x -> !x.getId().equals(id) && x.isActive() && AdminUser.OWNER.equals(x.getRole()))
                || (u.isActive() && AdminUser.OWNER.equals(u.getRole()));
        if (!remainingOwner) throw new IllegalArgumentException("At least one active Owner account is required");
        u.setTokenVersion(u.getTokenVersion() + 1);
        audit.warn("STAFF_UPDATED", id, u.getUsername() + " role=" + u.getRole() + " active=" + u.isActive());
        return repo.save(u);
    }
}
