package com.bapidigital.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Refuses messages that are too large before they are read into memory. Runs after the login check:
 * only owners and managers may send photos, everybody else sends small forms.
 */
public class BodyLimit extends OncePerRequestFilter {

    static final long FORM = 256 * 1024, STAFF = 1024 * 1024, PHOTOS = 32L * 1024 * 1024;

    static long limit(String path, Authentication a) {
        boolean photos = path.startsWith("/api/admin/products") || path.startsWith("/api/gallery/admin") || path.equals("/api/admin/config/settings");
        return photos && (has(a, "ROLE_OWNER") || has(a, "ROLE_MANAGER")) ? PHOTOS : has(a, "ROLE_STAFF") ? STAFF : FORM;
    }

    private static boolean has(Authentication a, String role) {
        return a != null && a.getAuthorities().stream().anyMatch(x -> role.equals(x.getAuthority()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        long max = limit(req.getRequestURI(), SecurityContextHolder.getContext().getAuthentication());
        if (req.getContentLengthLong() > max) {
            res.setStatus(413);
            res.setContentType("application/json");
            res.getWriter().write("{\"error\":\"This is too large to send\"}");
            return;
        }
        // No size was announced: count while reading
        chain.doFilter(req.getContentLengthLong() < 0 && req.getHeader("Transfer-Encoding") != null ? new Counted(req, max) : req, res);
    }

    private static final class Counted extends HttpServletRequestWrapper {
        private final long max;
        private ServletInputStream in;

        Counted(HttpServletRequest req, long max) { super(req); this.max = max; }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (in != null) return in;
            ServletInputStream from = super.getInputStream();
            return in = new ServletInputStream() {
                private long n;

                private int count(int read) throws IOException {
                    if (read > 0 && (n += read) > max) throw new IOException("Message too large");
                    return read;
                }

                @Override public int read() throws IOException { int b = from.read(); if (b >= 0) count(1); return b; }
                @Override public int read(byte[] b, int off, int len) throws IOException { return count(from.read(b, off, len)); }
                @Override public boolean isFinished() { return from.isFinished(); }
                @Override public boolean isReady() { return from.isReady(); }
                @Override public void setReadListener(ReadListener l) { from.setReadListener(l); }
            };
        }
    }
}
