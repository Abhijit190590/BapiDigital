package com.bapidigital;

import com.bapidigital.model.AdminConfig;
import com.bapidigital.model.AdminUser;
import com.bapidigital.repository.AdminConfigRepository;
import com.bapidigital.repository.AdminUserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
public class BapiDigitalApplication {

    private static final Logger logger = LoggerFactory.getLogger(BapiDigitalApplication.class);

    public static void main(String[] args) {
        // Order, invoice and deadline times are Indian time wherever the server runs (Render uses UTC)
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"));
        SpringApplication.run(BapiDigitalApplication.class, args);
    }

    @Bean
    CommandLineRunner initData(AdminUserRepository adminUserRepo,
                               AdminConfigRepository configRepo,
                               com.bapidigital.service.StaffService staff,
                               org.springframework.core.env.Environment env) {
        return args -> {
            // Older accounts used the single role "ADMIN"; they become OWNER.
            for (AdminUser u : adminUserRepo.findAll()) {
                if (u.getRole() == null || "ADMIN".equals(u.getRole())) {
                    u.setRole(AdminUser.OWNER);
                    adminUserRepo.save(u);
                    logger.info("Staff account {} migrated to role OWNER", u.getUsername());
                }
            }

            // The store's only owner comes from the server settings
            staff.applyOwnerSetting(env.getProperty("app.admin.default-username"), env.getProperty("app.admin.default-password"));

            // Create an empty config document; the real number is set from the admin dashboard
            // (or seeded once via APP_WHATSAPP_NUMBER). Never ship a fake placeholder number.
            if (configRepo.findAll().isEmpty()) {
                AdminConfig config = new AdminConfig();
                String seeded = env.getProperty("app.whatsapp-number", "").replaceAll("\\D", "");
                config.setWhatsappNumber(seeded.isEmpty() ? null : seeded);
                configRepo.save(config);
                logger.info(seeded.isEmpty() ? "Config created; set the WhatsApp number in the admin dashboard" : "Config created with WhatsApp number from APP_WHATSAPP_NUMBER");
            }
        };
    }
}
