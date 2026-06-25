package com.cvautomation.web.web;

import com.cvautomation.web.config.AppProperties;
import com.cvautomation.web.config.WebConfig;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.repository.AdminUserRepository;
import com.cvautomation.web.repository.CVRepository;
import com.cvautomation.web.repository.CandidatePurchaseRepository;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.repository.ClientSavedCandidateRepository;
import com.cvautomation.web.repository.EmailVerificationTokenRepository;
import com.cvautomation.web.repository.PasswordResetTokenRepository;
import com.cvautomation.web.security.ApiKeyService;
import com.cvautomation.web.security.PasswordHashService;
import com.cvautomation.web.services.EmailVerificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(AdminController.class)
@Import({WebConfig.class, AdminAuthInterceptor.class, CsrfInterceptor.class, CsrfTokenService.class, CsrfModelAdvice.class})
@SuppressWarnings("unused")
class AdminControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ClientRepository clientRepository;
    @MockBean
    private CandidatePurchaseRepository candidatePurchaseRepository;
    @MockBean
    private ClientSavedCandidateRepository clientSavedCandidateRepository;
    @MockBean
    private CVRepository cvRepository;
    @MockBean
    private AdminUserRepository adminUserRepository;
    @MockBean
    private PasswordResetTokenRepository passwordResetTokenRepository;
    @MockBean
    private EmailVerificationTokenRepository emailVerificationTokenRepository;
    @MockBean
    private ApiKeyService apiKeyService;
    @MockBean
    private PasswordHashService passwordHashService;
    @MockBean
    private EmailVerificationService emailVerificationService;
    @MockBean
    private AdminAuthenticationService adminAuthenticationService;
    @MockBean
    private AppProperties properties;

    @Test
    void unauthenticatedUserIsRedirectedFromAdminRoutes() throws Exception {
        mockMvc.perform(get("/admin/users"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void nonAdminSessionIsRedirectedFromAdminRoutes() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("clientId", 10L);

        mockMvc.perform(get("/admin/users").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void adminCanViewUsersWithModelAttributes() throws Exception {
        Client client = new Client();
        client.setId(1L);
        client.setName("Client One");
        client.setEmail("client@example.com");
        client.setUsername("client");
        client.setApiKeyHash("abcdef1234");
        client.setCreatedAt(LocalDateTime.parse("2026-06-25T10:00:00"));
        when(clientRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(client));

        mockMvc.perform(get("/admin/users").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/clients"))
                .andExpect(model().attributeExists("csrfToken"))
                .andExpect(model().attribute("clients", hasSize(1)));
    }

    @Test
    void missingEditClientRedirectsSafely() throws Exception {
        when(clientRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/admin/users/99/edit").session(adminSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/users"))
                .andExpect(flash().attribute("error", "Account not found."));
    }

    @Test
    void postWithoutValidCsrfIsRejected() throws Exception {
        mockMvc.perform(post("/admin/users/99/delete").session(adminSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteMissingClientRedirectsWithFlashError() throws Exception {
        MockHttpSession session = adminSession();
        String csrf = csrf(session);
        when(clientRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(post("/admin/users/99/delete")
                        .session(session)
                        .param("_csrf", csrf))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/users"))
                .andExpect(flash().attribute("error", "Account not found."));
    }

    @Test
    void createClientRedirectsToCreatedPage() throws Exception {
        MockHttpSession session = adminSession();
        String csrf = csrf(session);
        when(clientRepository.existsByEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(clientRepository.existsByUsernameIgnoreCase("newuser")).thenReturn(false);
        when(apiKeyService.generateRawKey()).thenReturn("raw-key");
        when(passwordHashService.hash("password")).thenReturn("hash");
        when(clientRepository.save(any(Client.class))).thenAnswer(invocation -> {
            Client client = invocation.getArgument(0);
            client.setId(22L);
            return client;
        });

        mockMvc.perform(post("/admin/users")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("name", "New User")
                        .param("email", "new@example.com")
                        .param("username", "newuser")
                        .param("password", "password"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/users/created"))
                .andExpect(flash().attribute("rawApiKey", "raw-key"));

        verify(emailVerificationService).sendVerificationEmail(any(Client.class));
    }

    private MockHttpSession adminSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(AdminAuthInterceptor.ADMIN_SESSION_ATTRIBUTE, true);
        return session;
    }

    private String csrf(MockHttpSession session) {
        String token = "test-csrf-token";
        session.setAttribute(CsrfTokenService.CSRF_SESSION_ATTRIBUTE, token);
        return token;
    }
}
