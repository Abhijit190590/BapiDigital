package com.bapidigital.controller;
 
import com.bapidigital.service.AdminConfigService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
 
import java.util.Map;
 
@RestController
@RequestMapping("/api/admin/config")
public class AdminConfigController {
 
    private final AdminConfigService configService;
    private final com.bapidigital.service.AuditService audit;
 
    public AdminConfigController(AdminConfigService configService, com.bapidigital.service.AuditService audit) {
        this.audit = audit;
        this.configService = configService;
    }
 
    @PutMapping("/settings")
    public ResponseEntity<?> updateSettings(@RequestBody Map<String, Object> settings) {
        configService.updateSiteSettings(settings);
        audit.info("SITE_SETTINGS_UPDATED", null, null);
        return ResponseEntity.ok(configService.getSiteSettings());
    }
}
