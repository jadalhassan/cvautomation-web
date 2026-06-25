package com.cvautomation.web.web;

import com.cvautomation.web.api.CandidateApiService;
import com.cvautomation.web.api.dto.CandidateListItemResponse;
import com.cvautomation.web.api.dto.CandidateListResponse;
import com.cvautomation.web.config.WebConfig;
import com.cvautomation.web.model.CandidateCV;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.repository.CandidatePurchaseRepository;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.repository.ClientSavedCandidateRepository;
import com.cvautomation.web.security.ApiKeyService;
import com.cvautomation.web.security.PasswordHashService;
import com.cvautomation.web.services.EmailVerificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ClientPortalController.class)
@Import({WebConfig.class, AdminAuthInterceptor.class, CsrfInterceptor.class, CsrfTokenService.class, CsrfModelAdvice.class})
@SuppressWarnings("unused")
class ClientPortalControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ClientRepository clientRepository;
    @MockBean
    private ApiKeyService apiKeyService;
    @MockBean
    private PasswordHashService passwordHashService;
    @MockBean
    private CandidateApiService candidateApiService;
    @MockBean
    private CandidatePurchaseRepository candidatePurchaseRepository;
    @MockBean
    private ClientSavedCandidateRepository clientSavedCandidateRepository;
    @MockBean
    private EmailVerificationService emailVerificationService;
    @MockBean
    private AdminAuthenticationService adminAuthenticationService;

    @Test
    void unauthenticatedCandidateAccessRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/alice/candidates"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void verifiedClientCanAccessOwnPortal() throws Exception {
        Client client = verifiedClient();
        when(clientRepository.findById(1L)).thenReturn(Optional.of(client));
        when(clientSavedCandidateRepository.findAllByClientIdOrderBySavedAtDesc(1L)).thenReturn(List.of());

        mockMvc.perform(get("/alice/candidates").session(clientSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("client/candidates"))
                .andExpect(model().attribute("client", client))
                .andExpect(model().attributeExists("savedCandidateIds"));
    }

    @Test
    void clientCannotAccessAnotherUsernamePath() throws Exception {
        when(clientRepository.findById(1L)).thenReturn(Optional.of(verifiedClient()));

        mockMvc.perform(get("/bob/candidates").session(clientSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/alice/candidates"));
    }

    @Test
    void candidateSearchAddsExpectedModelData() throws Exception {
        Client client = verifiedClient();
        when(clientRepository.findById(1L)).thenReturn(Optional.of(client));
        when(clientSavedCandidateRepository.findAllByClientIdOrderBySavedAtDesc(1L)).thenReturn(List.of());
        when(candidateApiService.searchCandidates(any(CandidateApiService.CandidateSearchRequest.class)))
                .thenReturn(new CandidateListResponse("java", 0, 20, 1,
                        List.of(new CandidateListItemResponse(10L, "Maya H.", LocalDateTime.now(), "Matched keywords: Java"))));

        mockMvc.perform(get("/alice/candidates").session(clientSession()).param("keyword", "java"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("result"))
                .andExpect(model().attribute("hasPrevious", false))
                .andExpect(model().attribute("hasNext", false));
    }

    @Test
    void invalidDateParameterRendersBadRequestSafely() throws Exception {
        when(clientRepository.findById(1L)).thenReturn(Optional.of(verifiedClient()));

        mockMvc.perform(get("/alice/candidates")
                        .session(clientSession())
                        .param("processedFrom", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(view().name("error/400"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Exception"))));
    }

    @Test
    void unverifiedClientLoginResendsVerificationAndRedirects() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String csrf = csrf(session);
        Client client = verifiedClient();
        client.setEmailVerified(false);
        when(adminAuthenticationService.matchesCredentials("alice", "password")).thenReturn(false);
        when(clientRepository.findByUsernameIgnoreCase("alice")).thenReturn(Optional.of(client));
        when(passwordHashService.matches("password", client.getPasswordHash())).thenReturn(true);

        mockMvc.perform(post("/login")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("username", "alice")
                        .param("password", "password"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(flash().attributeExists("error"));

        verify(emailVerificationService).sendVerificationEmail(client);
    }

    @Test
    void candidateDetailRequiresPriorAccess() throws Exception {
        when(clientRepository.findById(1L)).thenReturn(Optional.of(verifiedClient()));
        when(candidateApiService.hasViewedCandidate(1L, 10L)).thenReturn(false);

        mockMvc.perform(get("/alice/candidates/10").session(clientSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/alice/candidates"))
                .andExpect(flash().attribute("error", "Open this profile before viewing full details."));
    }

    @Test
    void missingCandidateDetailReturns404Page() throws Exception {
        when(clientRepository.findById(1L)).thenReturn(Optional.of(verifiedClient()));
        when(candidateApiService.hasViewedCandidate(1L, 10L)).thenReturn(true);
        when(candidateApiService.findCandidate(10L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/alice/candidates/10").session(clientSession()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @Test
    void saveCandidateMissingCandidateRedirectsWithError() throws Exception {
        MockHttpSession session = clientSession();
        String csrf = csrf(session);
        when(clientRepository.findById(1L)).thenReturn(Optional.of(verifiedClient()));
        when(candidateApiService.findCandidate(10L)).thenReturn(Optional.empty());

        mockMvc.perform(post("/alice/candidates/10/save")
                        .session(session)
                        .param("_csrf", csrf))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/alice/candidates"))
                .andExpect(flash().attribute("error", "Candidate not found."));
    }

    @Test
    void downloadRequiresSession() throws Exception {
        mockMvc.perform(get("/alice/candidates/10/cv"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string("Sign in before downloading CVs."));
    }

    @Test
    void downloadMissingCandidateReturns404() throws Exception {
        when(clientRepository.findById(1L)).thenReturn(Optional.of(verifiedClient()));
        when(candidateApiService.findDownloadableCandidate(1L, 10L)).thenReturn(Optional.empty());
        when(candidateApiService.findCandidate(10L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/alice/candidates/10/cv").session(clientSession()))
                .andExpect(status().isNotFound());
    }

    @Test
    void downloadViewedCandidateReturnsAttachment() throws Exception {
        CandidateCV candidate = new CandidateCV();
        candidate.setId(10L);
        candidate.setFileName("cv.pdf");
        candidate.setCvFile("PDF".getBytes());
        when(clientRepository.findById(1L)).thenReturn(Optional.of(verifiedClient()));
        when(candidateApiService.findDownloadableCandidate(1L, 10L)).thenReturn(Optional.of(candidate));
        when(candidateApiService.findCandidate(10L)).thenReturn(Optional.of(candidate));

        mockMvc.perform(get("/alice/candidates/10/cv").session(clientSession()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString("cv.pdf")));
    }

    private Client verifiedClient() {
        Client client = new Client();
        client.setId(1L);
        client.setName("Alice Client");
        client.setEmail("alice@example.com");
        client.setUsername("alice");
        client.setPasswordHash("hash");
        client.setEmailVerified(true);
        client.setCreatedAt(LocalDateTime.now());
        return client;
    }

    private MockHttpSession clientSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("clientId", 1L);
        return session;
    }

    private String csrf(MockHttpSession session) {
        String token = "test-csrf-token";
        session.setAttribute(CsrfTokenService.CSRF_SESSION_ATTRIBUTE, token);
        return token;
    }
}
