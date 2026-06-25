package com.cvautomation.web.web;

import com.cvautomation.web.security.ConstantTimeComparison;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Base64;

@Service
public class CsrfTokenService {

    public static final String CSRF_SESSION_ATTRIBUTE = "csrfToken";
    public static final String CSRF_PARAMETER = "_csrf";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public String getOrCreateToken(HttpSession session) {
        Object existing = session.getAttribute(CSRF_SESSION_ATTRIBUTE);
        if (existing instanceof String token && !token.isBlank()) {
            return token;
        }

        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        session.setAttribute(CSRF_SESSION_ATTRIBUTE, token);
        return token;
    }

    public boolean isValid(HttpSession session, String submittedToken) {
        if (session == null || submittedToken == null || submittedToken.isBlank()) {
            return false;
        }
        Object expected = session.getAttribute(CSRF_SESSION_ATTRIBUTE);
        return expected instanceof String token && ConstantTimeComparison.equals(token, submittedToken);
    }
}
