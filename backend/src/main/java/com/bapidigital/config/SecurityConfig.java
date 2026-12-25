package com.bapidigital.config;
 
import com.bapidigital.security.JwtAuthFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
 
@Configuration
@EnableWebSecurity
@org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
public class SecurityConfig {
 
    private final JwtAuthFilter jwtAuthFilter;
    private final com.bapidigital.service.AuditService audit;
 
    public SecurityConfig(JwtAuthFilter jwtAuthFilter, com.bapidigital.service.AuditService audit) {
        this.audit = audit;
        this.jwtAuthFilter = jwtAuthFilter;
    }
 
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Public endpoints
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                // Error pages keep their own status instead of turning into "Please log in"
                .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/gallery", "/api/gallery/*/image").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/categories").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/customer/register", "/api/customer/login", "/api/visits").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/legal/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/complaints", "/api/complaints/track").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/payments/webhook").permitAll()
                .requestMatchers("/api/customer/**", "/api/orders/**", "/api/payments/**").hasRole("CUSTOMER")
                // Role-based access for staff: OWNER > MANAGER > SUPPORT
                .requestMatchers("/api/admin/staff/**", "/api/admin/legal/**", "/api/admin/config/**",
                        "/api/admin/retention/**", "/api/admin/audit/**", "/api/admin/dpdp/**").hasRole("OWNER")
                .requestMatchers("/api/admin/products/**", "/api/categories/admin/**", "/api/gallery/admin/**")
                        .hasAnyRole("OWNER", "MANAGER")
                .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                .requestMatchers(HttpMethod.GET, "/sitemap.xml", "/api/sitemap.xml").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/config/whatsapp").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/config/settings", "/api/config/logo").permitAll()
                // Admin-only endpoints
                .requestMatchers("/api/admin/**").hasRole("STAFF")
                .requestMatchers("/api/gallery/admin/**").hasRole("STAFF")
                .requestMatchers("/api/auth/**").hasRole("STAFF")
                // All others require auth
                .anyRequest().authenticated()
            )
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> {
                    res.setStatus(401); res.setContentType("application/json");
                    res.getWriter().write("{\"error\":\"Please log in\"}");
                })
                .accessDeniedHandler((req, res, ex) -> {
                    audit.warn("ACCESS_DENIED", null, req.getMethod() + " " + req.getRequestURI());
                    res.setStatus(403); res.setContentType("application/json");
                    res.getWriter().write("{\"error\":\"You do not have permission to do this\"}");
                }))
            .headers(h -> h
                .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000))
                .frameOptions(f -> f.deny()))
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(new BodyLimit(), JwtAuthFilter.class);
 
        return http.build();
    }
 
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
