package com.bapidigital;

import com.bapidigital.model.AdminConfig;
import com.bapidigital.model.AdminUser;
import com.bapidigital.repository.AdminConfigRepository;
import com.bapidigital.repository.AdminUserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Value;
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
                               PasswordEncoder passwordEncoder,
                               org.springframework.core.env.Environment env) {
        return args -> {
            boolean createDefaultAdmin = Boolean.parseBoolean(env.getProperty("app.create-default-admin", "false"));
            String defaultUsername = env.getProperty("app.admin.default-username", "");
            String defaultPassword = env.getProperty("app.admin.default-password", "");

            if (createDefaultAdmin) {
                if (defaultUsername != null && !defaultUsername.isBlank() && defaultPassword != null && !defaultPassword.isBlank()) {
                    if (adminUserRepo.findByUsername(defaultUsername).isEmpty()) {
                        AdminUser admin = new AdminUser();
                        admin.setUsername(defaultUsername);
                        admin.setPassword(passwordEncoder.encode(defaultPassword));
                        admin.setRole(AdminUser.OWNER);
                        adminUserRepo.save(admin);
                        logger.info("✅ Default admin user created: {}", defaultUsername);
                    }
                } else {
                    logger.warn("app.create-default-admin=true but admin username/password not provided. Skipping seeding.");
                }
            }

            // Older accounts used the single role "ADMIN"; they become OWNER.
            for (AdminUser u : adminUserRepo.findAll()) {
                if (u.getRole() == null || "ADMIN".equals(u.getRole())) {
                    u.setRole(AdminUser.OWNER);
                    adminUserRepo.save(u);
                    logger.info("Staff account {} migrated to role OWNER", u.getUsername());
                }
            }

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
