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

    public Map<String, Object> getSiteSettings() {
        List<AdminConfig> configs = configRepository.findAll();
        if (configs.isEmpty()) {
            return new HashMap<>();
        }
        Map<String, Object> settings = configs.get(0).getSiteSettings();
        return settings != null ? settings : new HashMap<>();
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
