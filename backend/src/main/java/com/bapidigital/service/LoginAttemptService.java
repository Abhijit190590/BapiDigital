package com.bapidigital.service;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brute-force protection: after 5 failed logins for the same account (or 20 from the same IP)
 * further attempts are refused for 15 minutes. Failures are also written to the audit log.
 * Callers can fake the IP, so customer sign-ins also have a limit on the address that really connected.
 * Staff are left out of that one, so an attack on customers cannot lock the owner out.
 */
@Service
public class LoginAttemptService {

    private static final int MAX_PER_ACCOUNT = 5;
    private static final int MAX_PER_IP = 20;
    private static final int MAX_PER_NETWORK = 100;
    private static final Duration LOCK = Duration.ofMinutes(15);

    private record Attempts(int count, Instant first) {}

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final AuditService audit;

    public LoginAttemptService(AuditService audit) {
        this.audit = audit;
    }

    /** Throws if this account or IP is currently locked out. */
    public void checkAllowed(String account) {
        String ip = AuditService.clientIp();
        if (isLocked("acct:" + account, MAX_PER_ACCOUNT) || isLocked("ip:" + ip, MAX_PER_IP)
                || (account.startsWith("customer:") && isLocked("net:" + AuditService.networkIp(), MAX_PER_NETWORK))) {
            audit.recordAs("WARN", account, "LOGIN_BLOCKED_LOCKOUT", "Login refused during lockout");
            throw com.bapidigital.config.ApiException.tooMany("Too many failed attempts. Please try again in 15 minutes.");
        }
    }

    public void failed(String account, String kind) {
        String ip = AuditService.clientIp();
        int n = bump("acct:" + account);
        bump("ip:" + ip);
        if (account.startsWith("customer:")) bump("net:" + AuditService.networkIp());
        boolean locked = n >= MAX_PER_ACCOUNT;
        audit.recordAs(locked ? "ALERT" : "WARN", account, kind + "_LOGIN_FAILED",
                locked ? "Account locked for 15 minutes after " + n + " failed attempts" : "Failed attempt " + n);
    }

    /** For a signed-in person who must type the password again: 5 wrong tries, then a 15-minute wait. */
    public void checkConfirm(String who) {
        if (isLocked("confirm:" + who, MAX_PER_ACCOUNT))
            throw com.bapidigital.config.ApiException.tooMany("Too many wrong passwords. Please try again in 15 minutes.");
    }

    public void confirmFailed(String who) { bump("confirm:" + who); }

    @org.springframework.scheduling.annotation.Scheduled(fixedRate = 900_000)
    void forgetOld() { attempts.values().removeIf(a -> a.first().plus(LOCK).isBefore(Instant.now())); }

    public void succeeded(String account) {
        attempts.remove("acct:" + account);
    }

    private boolean isLocked(String key, int max) {
        Attempts a = attempts.get(key);
        if (a == null) return false;
        if (a.first().plus(LOCK).isBefore(Instant.now())) { attempts.remove(key); return false; }
        return a.count() >= max;
    }

    private int bump(String key) {
        return attempts.merge(key, new Attempts(1, Instant.now()), (old, one) ->
                old.first().plus(LOCK).isBefore(Instant.now()) ? one : new Attempts(old.count() + 1, old.first())).count();
    }
}
