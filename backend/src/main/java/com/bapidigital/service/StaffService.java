package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.AdminUser;
import com.bapidigital.repository.AdminUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;

/**
 * Staff accounts (owner only). The store has one owner, named in the server settings. Nobody, the owner included,
 * can change that account's role, disable it or delete it, and nobody else can be made an owner.
 */
@Service
public class StaffService {

    private final AdminUserRepository repo;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private static final Logger log = LoggerFactory.getLogger(StaffService.class);
    private static final String LOCKED = "The owner account cannot be disabled, deleted or given another role";

    public StaffService(AdminUserRepository repo, PasswordEncoder encoder, AuditService audit) {
        this.repo = repo;
        this.encoder = encoder;
        this.audit = audit;
    }

    public List<AdminUser> all() { return repo.findAll(); }

    /**
     * Makes the account in the server settings the store's only owner. Runs at every start.
     * The password is applied when it is new or was changed in the settings, not on every restart.
     */
    public void applyOwnerSetting(String username, String password) {
        username = username == null ? "" : username.trim();
        password = password == null ? "" : password.trim();
        if (username.isEmpty() || password.isEmpty()) {
            if (!username.isEmpty() || !password.isEmpty()) log.warn("Owner account not set up: the settings need both the username and the password");
            return;
        }
        AdminUser u = repo.findByUsername(username).orElse(null);
        boolean newPassword = u == null || u.getSettingPassword() == null || !encoder.matches(password, u.getSettingPassword());
        try {
            checkUsername(username);
            if (newPassword) PasswordPolicy.checkStaff(password);
        } catch (IllegalArgumentException e) {
            log.error("Owner account not set up from the settings: {}", e.getMessage());
            return;
        }
        if (u == null) {
            u = new AdminUser();
            u.setUsername(username);
            u.setName(username);
            u.setTokenVersion(firstTokenVersion());
        }
        if (newPassword || !AdminUser.OWNER.equals(u.getRole()) || !u.isActive()) {
            if (newPassword) {
                u.setPassword(encoder.encode(password));
                u.setSettingPassword(u.getPassword());
            }
            u.setRole(AdminUser.OWNER);
            u.setActive(true);
            u.setTokenVersion(u.getTokenVersion() + 1);
            repo.save(u);
            audit.recordAs("WARN", "system", "OWNER_SET", username + " set as owner from the server settings");
            log.info("Owner account {} set from the server settings", username);
        }
        for (AdminUser x : repo.findAll()) {
            if (!AdminUser.OWNER.equals(x.getRole()) || x.getUsername().equals(username)) continue;
            x.setRole(AdminUser.MANAGER);
            x.setActive(false);
            x.setTokenVersion(x.getTokenVersion() + 1);
            repo.save(x);
            audit.recordAs("WARN", "system", "STAFF_UPDATED", x.getUsername() + " is no longer an owner and was disabled");
        }
    }

    private static void checkUsername(String username) {
        if (username == null || !username.matches("[a-zA-Z0-9._-]{3,40}"))
            throw new IllegalArgumentException("Username must be 3-40 letters, numbers, dots, dashes or underscores");
    }

    private static void checkRole(String role) {
        if (AdminUser.OWNER.equals(role)) throw new IllegalArgumentException("The store has only one owner. Choose Manager or Support");
        if (!AdminUser.isValidRole(role)) throw new IllegalArgumentException("Role must be MANAGER or SUPPORT");
    }

    /** Different each time, so a sign-in from a deleted account never fits a new one with the same name. */
    private static int firstTokenVersion() { return (int) (System.currentTimeMillis() / 1000); }

    private boolean onlyOwner(AdminUser u) {
        return AdminUser.OWNER.equals(u.getRole()) && repo.findAll().stream().noneMatch(x -> !x.getId().equals(u.getId())
                && x.isActive() && AdminUser.OWNER.equals(x.getRole()));
    }

    public AdminUser create(String username, String name, String role, String password) {
        checkUsername(username);
        checkRole(role);
        ProductService.tooLong(name, 80, "Name");
        PasswordPolicy.checkStaff(password);
        if (repo.findByUsername(username).isPresent()) throw ApiException.conflict("That username is taken");
        AdminUser u = new AdminUser();
        u.setUsername(username);
        u.setName(name);
        u.setRole(role);
        u.setPassword(encoder.encode(password));
        u.setTokenVersion(firstTokenVersion());
        try { u = repo.save(u); }
        catch (org.springframework.dao.DuplicateKeyException e) { throw ApiException.conflict("That username is taken"); }
        audit.info("STAFF_CREATED", u.getId(), username + " as " + role);
        return u;
    }

    /** Changes role / active flag / password. Every change signs that person out everywhere. */
    public AdminUser update(String id, String role, Boolean active, String newPassword, String actingUsername) {
        AdminUser u = repo.findById(id).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        boolean self = u.getUsername().equals(actingUsername);
        boolean roleChange = role != null && !role.equals(u.getRole());
        if ((roleChange || Boolean.FALSE.equals(active)) && onlyOwner(u)) throw new IllegalArgumentException(LOCKED);
        if (roleChange) {
            checkRole(role);
            if (self) throw new IllegalArgumentException("You cannot change your own role");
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
        u.setTokenVersion(u.getTokenVersion() + 1);
        audit.warn("STAFF_UPDATED", id, u.getUsername() + " role=" + u.getRole() + " active=" + u.isActive());
        return repo.save(u);
    }

    /** Removes a staff account for good; that person is signed out at once. The audit log keeps what they did. */
    public void delete(String id, String actingUsername) {
        AdminUser u = repo.findById(id).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        if (onlyOwner(u)) throw new IllegalArgumentException(LOCKED);
        if (u.getUsername().equals(actingUsername)) throw new IllegalArgumentException("You cannot delete your own account");
        repo.delete(u);
        audit.warn("STAFF_DELETED", id, u.getUsername() + " (" + u.getRole() + ")");
    }
}
