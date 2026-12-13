package com.bapidigital.service;

/** Minimum password rules for staff and customer accounts. */
public final class PasswordPolicy {
    private PasswordPolicy() {}

    public static void check(String password) {
        if (password == null || password.length() < 8 || password.length() > 128) {
            throw new IllegalArgumentException("Password must be 8 to 128 characters long");
        }
        if (!password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            throw new IllegalArgumentException("Password must contain at least one letter and one number");
        }
    }
}
