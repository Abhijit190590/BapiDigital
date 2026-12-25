package com.bapidigital.controller;

import com.bapidigital.model.BusinessInfo;
import com.bapidigital.model.PolicyDocument;
import com.bapidigital.service.LegalService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** Public: /api/legal/**. Owner only: /api/admin/legal/** (see SecurityConfig). */
@RestController
public class LegalController {

    private final LegalService legal;

    public LegalController(LegalService legal) {
        this.legal = legal;
    }

    @GetMapping("/api/legal/business")
    public BusinessInfo business() {
        BusinessInfo b = legal.info();
        b.setUpdatedBy(null); // staff usernames are not public
        b.setPan(null);
        b.setAuditRetentionDays(null);
        b.setInactiveAccountDays(null);
        return b;
    }

    /** Everything, for the owner's form. */
    @GetMapping("/api/admin/legal/business")
    public BusinessInfo businessForOwner() { return legal.info(); }

    @GetMapping("/api/legal/policies")
    public List<Map<String, Object>> policies() {
        return legal.currentPolicies();
    }

    @GetMapping("/api/legal/policies/{type}")
    public PolicyDocument policy(@PathVariable String type) {
        PolicyDocument p = legal.current(type).orElseThrow(() -> new NoSuchElementException("Policy not published yet"));
        p.setPublishedBy(null);
        return p;
    }

    @GetMapping("/api/legal/policies/{type}/{version}")
    public PolicyDocument policyVersion(@PathVariable String type, @PathVariable int version) {
        PolicyDocument p = legal.version(type, version);
        p.setPublishedBy(null);
        return p;
    }

    // ---------- Owner ----------

    @PutMapping("/api/admin/legal/business")
    public BusinessInfo updateBusiness(@RequestBody BusinessInfo in, Principal p) {
        return legal.updateInfo(in, p.getName());
    }

    @GetMapping("/api/admin/legal/policies/{type}/history")
    public List<PolicyDocument> history(@PathVariable String type) {
        return legal.history(type);
    }

    public record PublishRequest(String title, String content, String changeSummary, boolean requiresReconsent) {}

    @PostMapping("/api/admin/legal/policies/{type}")
    public ResponseEntity<PolicyDocument> publish(@PathVariable String type, @RequestBody PublishRequest r, Principal p) {
        return ResponseEntity.ok(legal.publish(type, r.title(), r.content(), r.changeSummary(), r.requiresReconsent(), p.getName()));
    }
}
