package com.bapidigital.service;

import com.bapidigital.model.AuditLog;
import com.bapidigital.repository.AuditLogRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Writes audit entries. Never throws: auditing must not break the request it records. */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private final AuditLogRepository repo;

    public AuditService(AuditLogRepository repo) {
        this.repo = repo;
    }

    public void info(String action, String target, String details) { record("INFO", action, target, details, null); }
    public void warn(String action, String target, String details) { record("WARN", action, target, details, null); }
    public void alert(String action, String target, String details) { record("ALERT", action, target, details, null); }

    /** For events with no logged-in user yet (e.g. a login attempt). */
    public void recordAs(String severity, String actor, String action, String details) {
        record(severity, action, null, details, actor);
    }

    private void record(String severity, String action, String target, String details, String actorOverride) {
        try {
            AuditLog e = new AuditLog();
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            boolean loggedIn = auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal());
            e.setActor(actorOverride != null ? actorOverride : loggedIn ? auth.getName() : "anonymous");
            e.setActorRole(loggedIn ? auth.getAuthorities().stream()
                    .filter(a -> !"ROLE_STAFF".equals(a.getAuthority())).findFirst()
                    .map(a -> a.getAuthority().replace("ROLE_", "")).orElse(null) : null);
            e.setSeverity(severity);
            e.setAction(action);
            e.setTarget(target);
            e.setDetails(details != null && details.length() > 500 ? details.substring(0, 500) : details);
            e.setIp(clientIp());
            String via = networkIp();
            e.setVia(via == null || via.equals(e.getIp()) ? null : via);
            repo.save(e);
            if (!"INFO".equals(severity)) log.warn("[AUDIT {}] {} by {} from {}: {}", severity, action, e.getActor(), e.getIp(), details);
        } catch (Exception ex) {
            log.error("Could not write audit log for {}", action, ex);
        }
    }

    public static String clientIp() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes sra)) return null;
        HttpServletRequest req = sra.getRequest();
        String fwd = req.getHeader("X-Forwarded-For"); // set by Render / Netlify proxies
        String first = fwd == null ? "" : fwd.split(",", 2)[0].trim();
        return isIp(first) ? first : req.getRemoteAddr();
    }

    private static boolean isIp(String s) { return s.matches("[0-9a-fA-F.:]{3,45}"); }

    /**
     * The last address in X-Forwarded-For, added by our own hosting. Earlier ones come from the caller and can be faked.
     * Visitors who come through Netlify share a few of these, so limits on it must be generous.
     */
    public static String networkIp() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes sra)) return null;
        HttpServletRequest req = sra.getRequest();
        String fwd = req.getHeader("X-Forwarded-For");
        String last = fwd == null ? "" : fwd.substring(fwd.lastIndexOf(',') + 1).trim();
        return isIp(last) ? last : req.getRemoteAddr();
    }
}
