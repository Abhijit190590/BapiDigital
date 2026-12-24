package com.bapidigital.service;

/** Minimum password rules for staff and customer accounts. */
public final class PasswordPolicy {
    private PasswordPolicy() {}

    private static final java.util.Set<String> COMMON = java.util.Set.of("password1", "password12", "password123", "passw0rd", "admin123", "admin1234",
            "qwerty123", "abc12345", "abcd1234", "a1234567", "1234567a", "india123", "welcome1", "welcome123", "iloveyou1", "bapi1234", "bapidigital1");

    /** Staff accounts reach customer data, so they need a longer password. */
    public static void checkStaff(String password) {
        if (password == null || password.length() < 10) throw new IllegalArgumentException("Staff passwords need at least 10 characters");
        check(password);
    }

    public static void check(String password) {
        // bcrypt reads only the first 72 bytes, so anything longer would give false comfort
        if (password == null || password.length() < 8 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password must be 8 to 72 characters long");
        }
        if (!password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            throw new IllegalArgumentException("Password must contain at least one letter and one number");
        }
        if (COMMON.contains(password.toLowerCase())) throw new IllegalArgumentException("This password is too easy to guess. Please choose another.");
    }
}
