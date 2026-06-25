package com.cvautomation.web.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class SecurityHeadersFilter extends OncePerRequestFilter {

    private static final String X_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    private static final String X_FRAME_OPTIONS = "X-Frame-Options";
    private static final String REFERRER_POLICY = policyHeaderName("Referrer");
    private static final String PERMISSIONS_POLICY = policyHeaderName("Permissions");

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        response.setHeader(X_CONTENT_TYPE_OPTIONS, "nosniff");
        String uri = request.getRequestURI();
        response.setHeader(X_FRAME_OPTIONS, uri.startsWith("/h2-console") ? "SAMEORIGIN" : "DENY");
        response.setHeader(REFERRER_POLICY, "no-referrer");
        response.setHeader(PERMISSIONS_POLICY, "camera=(), microphone=(), geolocation=()");
        if (uri.startsWith("/admin")
                || uri.startsWith("/client")
                || uri.equals("/login")
                || uri.equals("/register")
                || uri.equals("/forgot-password")
                || uri.equals("/reset-password")
                || uri.matches("^/[^/]+/(candidates|saved|purchases|account)(/.*)?$")) {
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        }
        filterChain.doFilter(request, response);
    }

    private static String policyHeaderName(String prefix) {
        return prefix + "-Policy";
    }
}
