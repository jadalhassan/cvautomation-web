package com.cvautomation.web.web;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;

class CsrfInterceptorTest {

    private final CsrfTokenService csrfTokenService = new CsrfTokenService();
    private final CsrfInterceptor interceptor = new CsrfInterceptor(csrfTokenService);

    @Test
    void safeHttpMethodsPassWithoutToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isTrue();
    }

    @Test
    void unsafeMethodRejectsMissingToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void unsafeMethodRejectsInvalidToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CsrfTokenService.CSRF_SESSION_ATTRIBUTE, "expected");
        request.setSession(session);
        request.setParameter(CsrfTokenService.CSRF_PARAMETER, "submitted");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void unsafeMethodAllowsValidToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        MockHttpSession session = new MockHttpSession();
        String token = csrfTokenService.getOrCreateToken(session);
        request.setSession(session);
        request.setParameter(CsrfTokenService.CSRF_PARAMETER, token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isTrue();
    }
}
