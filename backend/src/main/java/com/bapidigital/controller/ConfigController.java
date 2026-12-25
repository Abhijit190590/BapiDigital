package com.bapidigital.controller;
 
import com.bapidigital.service.AdminConfigService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
 
import java.util.Map;
 
@RestController
@RequestMapping("/api/config")
public class ConfigController {
 
    private final AdminConfigService configService;
 
    public ConfigController(AdminConfigService configService) {
        this.configService = configService;
    }
 
    @GetMapping("/whatsapp")
    public ResponseEntity<?> getWhatsAppNumber() {
        String number = configService.getWhatsAppNumber();
        return ResponseEntity.ok(Map.of("whatsappNumber", number == null ? "" : number));
    }

    @GetMapping("/logo")
    public ResponseEntity<byte[]> logo(@RequestParam(required = false) String v) {
        return configService.logo(v);
    }

    @GetMapping("/settings")
    public ResponseEntity<?> getSettings() {
        return ResponseEntity.ok(configService.getSiteSettings());
    }
}
