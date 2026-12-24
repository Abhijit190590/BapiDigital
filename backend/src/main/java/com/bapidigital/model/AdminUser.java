package com.bapidigital.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * A staff account of Bapi Digital.
 * Roles: OWNER (everything, incl. staff and legal settings; only one, see StaffService), MANAGER (catalogue, orders, complaints),
 * SUPPORT (orders, complaints, customer look-up; read-only catalogue).
 * The legacy role "ADMIN" is migrated to OWNER at startup.
 */
@Data
@Document(collection = "admin_users")
public class AdminUser {

    public static final String OWNER = "OWNER";
    public static final String MANAGER = "MANAGER";
    public static final String SUPPORT = "SUPPORT";

    @Id
    private String id;

    @Indexed(unique = true)
    private String username;

    private String name;

    @JsonIgnore
    private String password;

    private String role;

    private boolean active = true;

    /** Hash of the owner password last taken from the server settings, so a restart does not undo a later change. */
    @JsonIgnore
    private String settingPassword;

    @JsonIgnore
    private int tokenVersion = 0;

    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime lastLoginAt;

    public static boolean isValidRole(String role) {
        return OWNER.equals(role) || MANAGER.equals(role) || SUPPORT.equals(role);
    }
}
