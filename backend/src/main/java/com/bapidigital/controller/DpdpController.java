package com.bapidigital.controller;

import com.bapidigital.model.*;
import com.bapidigital.service.DpdpService;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.Map;

/** Data protection (DPDP Act 2023, DPDP Rules 2025). /api/admin/dpdp/** is owner only (SecurityConfig). */
@RestController
public class DpdpController {

    private final DpdpService dpdp;

    public DpdpController(DpdpService dpdp) { this.dpdp = dpdp; }

    // ---------- Public and customer ----------
    @GetMapping("/api/legal/notice")
    public Map<String, Object> notice() { return dpdp.notice(); }

    @GetMapping("/api/customer/privacy-summary")
    public Map<String, Object> summary(Principal p) { return dpdp.summary(p.getName()); }

    @GetMapping("/api/customer/data-export")
    public Map<String, Object> export(Principal p) { return dpdp.export(p.getName()); }

    @GetMapping("/api/customer/breach-notices")
    public List<Map<String, Object>> breachNotices(Principal p) { return dpdp.noticesFor(p.getName()); }

    // ---------- Owner ----------
    @GetMapping("/api/admin/dpdp")
    public Map<String, Object> overview() { return dpdp.overview(); }

    @PutMapping("/api/admin/dpdp/processors")
    public DpdpRecord processors(@RequestBody List<DpdpRecord.Processor> list) { return dpdp.saveProcessors(list); }

    @PutMapping("/api/admin/dpdp/confirm/{key}")
    public DpdpRecord confirm(@PathVariable String key, @RequestBody Map<String, Object> b, Principal p) {
        return dpdp.confirm(key, Boolean.TRUE.equals(b.get("done")), p.getName());
    }

    @PutMapping("/api/admin/dpdp/notice/{lang}")
    public DpdpRecord translate(@PathVariable String lang, @RequestBody Map<String, String> b) { return dpdp.translate(lang, b.get("text")); }

    @PostMapping("/api/admin/dpdp/breaches")
    public Breach create(@RequestBody Breach b, Principal p) { return dpdp.createBreach(b, p.getName()); }

    @PutMapping("/api/admin/dpdp/breaches/{id}")
    public Breach update(@PathVariable String id, @RequestBody Breach b) { return dpdp.updateBreach(id, b); }

    /** step: board-told, board-report or customers */
    @PostMapping("/api/admin/dpdp/breaches/{id}/{step}")
    public Breach step(@PathVariable String id, @PathVariable String step) { return dpdp.breachStep(id, step); }

    @GetMapping("/api/admin/dpdp/breaches/{id}/contacts")
    public List<String> contacts(@PathVariable String id) { return dpdp.breachContacts(id); }

    @PostMapping("/api/admin/dpdp/inactive/{id}")
    public Map<String, Object> inactiveNoticeSent(@PathVariable String id) { return dpdp.inactiveNoticeSent(id); }

    @PostMapping("/api/admin/dpdp/closed/{id}")
    public Map<String, Object> openClosed(@PathVariable String id, @RequestBody Map<String, String> b) { return dpdp.openClosed(id, b.get("reason")); }
}
