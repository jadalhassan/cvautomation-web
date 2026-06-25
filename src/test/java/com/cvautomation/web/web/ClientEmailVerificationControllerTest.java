package com.cvautomation.web.web;

import com.cvautomation.web.config.WebConfig;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.services.EmailVerificationService;
import com.cvautomation.web.services.VerificationEmailResendLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ClientEmailVerificationController.class)
@Import({WebConfig.class, AdminAuthInterceptor.class, CsrfInterceptor.class, CsrfTokenService.class, CsrfModelAdvice.class})
class ClientEmailVerificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private EmailVerificationService emailVerificationService;
    @MockBean
    private ClientRepository clientRepository;
    @MockBean
    private VerificationEmailResendLimiter verificationEmailResendLimiter;

    @Test
    void resendForUnverifiedAccountSendsGenericMessage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String csrf = csrf(session);
        Client client = unverifiedClient();
        when(clientRepository.findByEmailIgnoreCase("client@example.com")).thenReturn(Optional.of(client));

        mockMvc.perform(post("/resend-verification")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("email", "client@example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/resend-verification"))
                .andExpect(flash().attribute("message", ClientEmailVerificationController.GENERIC_RESEND_MESSAGE));

        verify(emailVerificationService).resendVerificationEmailIfNeeded(client);
    }

    @Test
    void resendForUnknownEmailDoesNotLeakAccountExistence() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String csrf = csrf(session);
        when(clientRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());

        mockMvc.perform(post("/resend-verification")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("email", "missing@example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/resend-verification"))
                .andExpect(flash().attribute("message", ClientEmailVerificationController.GENERIC_RESEND_MESSAGE));

        verify(emailVerificationService, never()).resendVerificationEmailIfNeeded(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rateLimitedResendRedirectsWithError() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String csrf = csrf(session);
        when(verificationEmailResendLimiter.isRateLimited("client@example.com")).thenReturn(true);

        mockMvc.perform(post("/resend-verification")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("email", "client@example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/resend-verification"))
                .andExpect(flash().attributeExists("error"));

        verify(clientRepository, never()).findByEmailIgnoreCase(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void mailServiceFailureStillUsesGenericPublicMessage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String csrf = csrf(session);
        Client client = unverifiedClient();
        when(clientRepository.findByEmailIgnoreCase("client@example.com")).thenReturn(Optional.of(client));
        doThrow(new RuntimeException("mail provider unavailable"))
                .when(emailVerificationService).resendVerificationEmailIfNeeded(client);

        mockMvc.perform(post("/resend-verification")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("email", "client@example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/resend-verification"))
                .andExpect(flash().attribute("message", ClientEmailVerificationController.GENERIC_RESEND_MESSAGE));
    }

    @Test
    void resendRequiresCsrf() throws Exception {
        mockMvc.perform(post("/resend-verification").param("email", "client@example.com"))
                .andExpect(status().isForbidden());
    }

    private Client unverifiedClient() {
        Client client = new Client();
        client.setId(1L);
        client.setEmail("client@example.com");
        client.setEmailVerified(false);
        return client;
    }

    private String csrf(MockHttpSession session) {
        String token = "test-csrf-token";
        session.setAttribute(CsrfTokenService.CSRF_SESSION_ATTRIBUTE, token);
        return token;
    }
}
