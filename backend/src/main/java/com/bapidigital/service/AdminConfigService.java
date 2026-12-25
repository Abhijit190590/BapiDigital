package com.bapidigital.service;
 
import com.bapidigital.model.AdminConfig;
import com.bapidigital.repository.AdminConfigRepository;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
 
@Service
public class AdminConfigService {
 
    private final AdminConfigRepository configRepository;
 
    public AdminConfigService(AdminConfigRepository configRepository) {
        this.configRepository = configRepository;
    }
 
    public String getWhatsAppNumber() {
        List<AdminConfig> configs = configRepository.findAll();
        if (configs.isEmpty()) {
            return ""; // not configured yet
        }
        return configs.get(0).getWhatsappNumber();
    }
 
    public AdminConfig updateWhatsAppNumber(String number) {
        // wa.me links need digits only (country code + number, no '+' or spaces)
        String digits = number == null ? "" : number.replaceAll("[\\s+()-]", "");
        if (!digits.matches("\\d{10,15}")) {
            throw new IllegalArgumentException("WhatsApp number must be 10-15 digits including country code, e.g. 919876543210");
        }
        number = digits;
        List<AdminConfig> configs = configRepository.findAll();
        AdminConfig config;
        if (configs.isEmpty()) {
            config = new AdminConfig();
        } else {
            config = configs.get(0);
        }
        config.setWhatsappNumber(number);
        return configRepository.save(config);
    }

    private static final String LOGO = "/api/config/logo";

    private String storedLogo() {
        List<AdminConfig> configs = configRepository.findAll();
        Map<String, Object> s = configs.isEmpty() ? null : configs.get(0).getSiteSettings();
        return s == null || s.get("logoUrl") == null ? null : s.get("logoUrl").toString();
    }

    public org.springframework.http.ResponseEntity<byte[]> logo(String version) {
        String logo = storedLogo();
        if (logo == null || !logo.startsWith("data:")) throw new java.util.NoSuchElementException("No logo");
        return ImageUrls.send(logo, Integer.toHexString(logo.hashCode()).equals(version));
    }

    public Map<String, Object> getSiteSettings() {
        List<AdminConfig> configs = configRepository.findAll();
        if (configs.isEmpty()) {
            return new HashMap<>();
        }
        Map<String, Object> settings = configs.get(0).getSiteSettings();
        if (settings == null) return new HashMap<>();
        settings = new HashMap<>(settings);
        // The logo has its own address, so it is not sent again with every page
        if (String.valueOf(settings.get("logoUrl")).startsWith("data:")) settings.put("logoUrl", LOGO + "?v=" + Integer.toHexString(settings.get("logoUrl").hashCode()));
        return settings;
    }

    public AdminConfig updateSiteSettings(Map<String, Object> settings) {
        if (settings == null) {
            throw new IllegalArgumentException("Settings are required");
        }
        for (String key : new String[]{"colorPrimary", "colorBgPrimary", "colorTextPrimary", "colorBgDark", "colorTextDark"}) {
            Object v = settings.get(key);
            if (v != null && !v.toString().matches("#[0-9a-fA-F]{3,8}")) {
                throw new IllegalArgumentException(key + " must be a hex colour like #6366f1");
            }
        }
        settings = new HashMap<>(settings);
        // An unchanged logo comes back as its address; keep the stored one
        if (String.valueOf(settings.get("logoUrl")).matches("(https?://[^/]+)?" + LOGO + "(\\?.*)?")) settings.put("logoUrl", storedLogo());
        settings.forEach((k, v) -> { if (!"logoUrl".equals(k) && v != null) ProductService.tooLong(v.toString(), 100_000, k); });
        Object logo = settings.get("logoUrl");
        if (logo != null && !logo.toString().isBlank()) {
            ImageValidator.validate(logo.toString());
        }
        List<AdminConfig> configs = configRepository.findAll();
        AdminConfig config;
        if (configs.isEmpty()) {
            config = new AdminConfig();
        } else {
            config = configs.get(0);
        }
        config.setSiteSettings(settings);
        return configRepository.save(config);
    }
}
