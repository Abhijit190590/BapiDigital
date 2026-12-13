package com.bapidigital.security;

import com.bapidigital.repository.AdminUserRepository;
import com.bapidigital.repository.CustomerRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Authenticates requests carrying a Bearer token. The account is re-checked on every request,
 * so a blocked account, a removed staff member or a password change takes effect immediately.
 * Staff get ROLE_STAFF plus ROLE_OWNER / ROLE_MANAGER / ROLE_SUPPORT; customers get ROLE_CUSTOMER
 * and their principal name is their customer id.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtTokenProvider tokenProvider;
    private final AdminUserRepository staffRepo;
    private final CustomerRepository customerRepo;

    public JwtAuthFilter(JwtTokenProvider tokenProvider, AdminUserRepository staffRepo, CustomerRepository customerRepo) {
        this.tokenProvider = tokenProvider;
        this.staffRepo = staffRepo;
        this.customerRepo = customerRepo;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            Claims c = tokenProvider.parse(header.substring(7));
            if (c != null) authenticate(c);
        }
        chain.doFilter(request, response);
    }

    private void authenticate(Claims c) {
        String sub = c.getSubject();
        String type = c.get("typ", String.class);
        Integer ver = c.get("ver", Integer.class);
        if (!StringUtils.hasText(sub) || ver == null) return; // old-format tokens are not accepted

        List<SimpleGrantedAuthority> authorities = null;
        if (JwtTokenProvider.STAFF.equals(type)) {
            authorities = staffRepo.findByUsername(sub)
                    .filter(u -> u.isActive() && u.getTokenVersion() == ver)
                    .map(u -> List.of(new SimpleGrantedAuthority("ROLE_STAFF"),
                            new SimpleGrantedAuthority("ROLE_" + u.getRole())))
                    .orElse(null);
        } else if (JwtTokenProvider.CUSTOMER.equals(type)) {
            authorities = customerRepo.findById(sub)
                    .filter(u -> u.isActive() && u.getTokenVersion() == ver)
                    .map(u -> List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                    .orElse(null);
        }
        if (authorities != null) {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(sub, null, authorities));
        }
    }
}
