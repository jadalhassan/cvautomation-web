package com.cvautomation.web.web;

import com.cvautomation.web.api.CandidateApiService;
import com.cvautomation.web.api.CandidateApiService.CandidateSearchRequest;
import com.cvautomation.web.api.dto.CandidateDetailResponse;
import com.cvautomation.web.api.dto.CandidateListResponse;
import com.cvautomation.web.model.CandidateCV;
import com.cvautomation.web.model.CandidatePurchase;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.model.ClientSavedCandidate;
import com.cvautomation.web.repository.CandidatePurchaseRepository;
import com.cvautomation.web.repository.ClientSavedCandidateRepository;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.security.ApiKeyService;
import com.cvautomation.web.security.PasswordHashService;
import com.cvautomation.web.services.EmailVerificationService;
import com.cvautomation.web.util.CvDownloadResponseFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Controller
public class ClientPortalController {

    private static final Logger logger = LoggerFactory.getLogger(ClientPortalController.class);
    private static final String CLIENT_ID_SESSION_ATTRIBUTE = "clientId";
    private static final String SAVED_SOURCE = "saved";
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final ClientRepository clientRepository;
    private final ApiKeyService apiKeyService;
    private final PasswordHashService passwordHashService;
    private final CandidateApiService candidateApiService;
    private final CandidatePurchaseRepository candidatePurchaseRepository;
    private final ClientSavedCandidateRepository clientSavedCandidateRepository;
    private final EmailVerificationService emailVerificationService;
    private final AdminAuthenticationService adminAuthenticationService;

    public ClientPortalController(ClientRepository clientRepository,
                                  ApiKeyService apiKeyService,
                                  PasswordHashService passwordHashService,
                                  CandidateApiService candidateApiService,
                                  CandidatePurchaseRepository candidatePurchaseRepository,
                                  ClientSavedCandidateRepository clientSavedCandidateRepository,
                                  EmailVerificationService emailVerificationService,
                                  AdminAuthenticationService adminAuthenticationService) {
        this.clientRepository = clientRepository;
        this.apiKeyService = apiKeyService;
        this.passwordHashService = passwordHashService;
        this.candidateApiService = candidateApiService;
        this.candidatePurchaseRepository = candidatePurchaseRepository;
        this.clientSavedCandidateRepository = clientSavedCandidateRepository;
        this.emailVerificationService = emailVerificationService;
        this.adminAuthenticationService = adminAuthenticationService;
    }

    @GetMapping({"/", "/client"})
    public String home(HttpSession session) {
        return authenticatedClient(session)
                .map(client -> redirectToUserPath(client, "/candidates"))
                .orElse("redirect:/login");
    }

    @GetMapping({"/login", "/client/login"})
    public String login() {
        return "client/login";
    }

    @GetMapping({"/register", "/client/register"})
    public String register() {
        return "client/register";
    }

    @PostMapping({"/register", "/client/register"})
    public String register(@RequestParam String name,
                           @RequestParam String email,
                           @RequestParam String username,
                           @RequestParam String password,
                           RedirectAttributes redirectAttributes) {
        String trimmedName = name.trim();
        String trimmedEmail = email.trim();
        String trimmedUsername = username.trim();
        if (trimmedName.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "User name is required.");
            return "redirect:/register";
        }
        if (trimmedEmail.isBlank() || !EMAIL_PATTERN.matcher(trimmedEmail).matches()) {
            redirectAttributes.addFlashAttribute("error", "A valid email address is required.");
            return "redirect:/register";
        }
        if (trimmedUsername.isBlank() || password.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Username and password are required.");
            return "redirect:/register";
        }
        if (clientRepository.existsByEmailIgnoreCase(trimmedEmail)) {
            redirectAttributes.addFlashAttribute("error", "Email is already registered.");
            return "redirect:/register";
        }
        if (clientRepository.existsByUsernameIgnoreCase(trimmedUsername)) {
            redirectAttributes.addFlashAttribute("error", "Username is already taken.");
            return "redirect:/register";
        }

        String rawKey = apiKeyService.generateRawKey();
        Client client = new Client();
        client.setName(trimmedName);
        client.setEmail(trimmedEmail);
        client.setEmailVerified(false);
        client.setUsername(trimmedUsername);
        client.setPasswordHash(passwordHashService.hash(password));
        client.setApiKeyHash(apiKeyService.hash(rawKey));
        client.setCreatedAt(java.time.LocalDateTime.now());
        Client saved = clientRepository.save(client);

        emailVerificationService.sendVerificationEmail(saved);
        logger.info("Client {} registered through portal", saved.getId());
        redirectAttributes.addFlashAttribute("clientName", saved.getName());
        redirectAttributes.addFlashAttribute("message", "Account created. Check your email to verify the account before signing in.");
        return "redirect:/registered";
    }

    @GetMapping({"/registered", "/client/registered"})
    public String registered(Model model) {
        if (!model.containsAttribute("clientName")) {
            return "redirect:/login";
        }
        return "client/registered";
    }

    @PostMapping({"/login", "/client/login"})
    public String login(@RequestParam String username,
                        @RequestParam String password,
                        HttpServletRequest request,
                        RedirectAttributes redirectAttributes) {
        if (adminAuthenticationService.matchesCredentials(username, password)) {
            request.changeSessionId();
            HttpSession session = request.getSession();
            session.removeAttribute(CLIENT_ID_SESSION_ATTRIBUTE);
            session.setAttribute(AdminAuthInterceptor.ADMIN_SESSION_ATTRIBUTE, true);
            logger.info("Console user {} signed in through shared login", username);
            return "redirect:/admin";
        }

        Optional<Client> client = clientRepository.findByUsernameIgnoreCase(username.trim());
        if (client.isEmpty() || !passwordHashService.matches(password, client.get().getPasswordHash())) {
            redirectAttributes.addFlashAttribute("error", "Invalid username or password.");
            return "redirect:/login";
        }
        if (!client.get().isEmailVerified()) {
            emailVerificationService.sendVerificationEmail(client.get());
            redirectAttributes.addFlashAttribute("error", "Verify your email before signing in. A new verification link has been sent.");
            return "redirect:/login";
        }

        request.changeSessionId();
        HttpSession session = request.getSession();
        session.setAttribute(CLIENT_ID_SESSION_ATTRIBUTE, client.get().getId());
        logger.info("Account {} signed in to portal", client.get().getId());
        return redirectToUserPath(client.get(), "/candidates");
    }

    @PostMapping({"/{username}/logout", "/client/logout"})
    public String logout(@PathVariable(required = false) String username,
                         HttpSession session) {
        authenticatedClient(session)
                .filter(client -> username != null && !client.getUsername().equalsIgnoreCase(username))
                .ifPresent(client -> logger.warn("Logout path username {} does not match session client {}", username, client.getId()));
        session.invalidate();
        return "redirect:/login";
    }

    @GetMapping({"/{username}", "/{username}/candidates", "/client/candidates"})
    public String candidates(@RequestParam(defaultValue = "") String keyword,
                             @RequestParam(defaultValue = "") String track,
                             @RequestParam(required = false) LocalDate processedFrom,
                             @RequestParam(required = false) LocalDate processedTo,
                             @RequestParam(defaultValue = "false") boolean savedOnly,
                             @RequestParam(defaultValue = "false") boolean unlockedOnly,
                             @RequestParam(defaultValue = "newest") String sort,
                             @RequestParam(defaultValue = "0") int page,
                             @PathVariable(required = false) String username,
                             HttpServletRequest request,
                             HttpServletResponse servletResponse,
                             HttpSession session,
                             Model model) {
        Optional<Client> client = authenticatedClient(session);
        if (client.isEmpty()) {
            if (isBareUnknownUsernamePath(username, request)) {
                servletResponse.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return "error/404";
            }
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, client.get())) {
            return redirectToUserPath(client.get(), "/candidates");
        }

        String searchText = hasText(keyword) ? keyword : track;
        model.addAttribute("client", client.get());
        model.addAttribute("keyword", searchText);
        model.addAttribute("track", "");
        model.addAttribute("processedFrom", processedFrom);
        model.addAttribute("processedTo", processedTo);
        model.addAttribute("savedOnly", savedOnly);
        model.addAttribute("unlockedOnly", unlockedOnly);
        model.addAttribute("sort", normalizeSort(sort));
        model.addAttribute("page", Math.max(page, 0));
        Set<Long> savedCandidateIds = clientSavedCandidateRepository
                .findAllByClientIdOrderBySavedAtDesc(client.get().getId())
                .stream()
                .map(ClientSavedCandidate::getCandidateId)
                .collect(Collectors.toSet());
        model.addAttribute("savedCandidateIds", savedCandidateIds);
        if (hasText(searchText)) {
            CandidateListResponse response = candidateApiService.searchCandidates(new CandidateSearchRequest(
                    client.get().getId(),
                    searchText,
                    "",
                    null,
                    null,
                    false,
                    false,
                    "newest",
                    Math.max(page, 0),
                    DEFAULT_PAGE_SIZE));
            model.addAttribute("result", response);
            model.addAttribute("hasPrevious", response.page() > 0);
            model.addAttribute("hasNext", ((long) (response.page() + 1) * response.size()) < response.totalCount());
        }
        return "client/candidates";
    }

    @PostMapping({"/{username}/candidates/{id}/buy", "/client/candidates/{id}/buy"})
    public String buyCandidate(@PathVariable(required = false) String username,
                               @PathVariable Long id,
                               HttpSession session,
                               RedirectAttributes redirectAttributes) {
        Optional<Client> client = authenticatedClient(session);
        if (client.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, client.get())) {
            return redirectToUserPath(client.get(), "/candidates");
        }

        Optional<CandidateDetailResponse> candidate = candidateApiService.viewCandidate(client.get().getId(), id);
        if (candidate.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Candidate not found.");
            return redirectToUserPath(client.get(), "/candidates");
        }

        redirectAttributes.addFlashAttribute("message", "Profile opened successfully.");
        return redirectToUserPath(client.get(), "/candidates/" + id);
    }

    @PostMapping({"/{username}/candidates/{id}/save", "/client/candidates/{id}/save"})
    public String saveCandidate(@PathVariable(required = false) String username,
                                @PathVariable Long id,
                                @RequestParam(defaultValue = "") String track,
                                @RequestParam(defaultValue = "0") int page,
                                HttpSession session,
                                RedirectAttributes redirectAttributes) {
        Optional<Client> client = authenticatedClient(session);
        if (client.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, client.get())) {
            return redirectToCandidateList(client.get(), track, page);
        }
        if (candidateApiService.findCandidate(id).isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Candidate not found.");
            return redirectToCandidateList(client.get(), track, page);
        }

        ClientSavedCandidate savedCandidate = new ClientSavedCandidate();
        savedCandidate.setClientId(client.get().getId());
        savedCandidate.setCandidateId(id);
        savedCandidate.setSavedAt(LocalDateTime.now());
        try {
            clientSavedCandidateRepository.saveAndFlush(savedCandidate);
            redirectAttributes.addFlashAttribute("message", "Profile added to saved profiles.");
        } catch (DataIntegrityViolationException exception) {
            redirectAttributes.addFlashAttribute("message", "Profile is already saved.");
        }
        return redirectToCandidateList(client.get(), track, page);
    }

    @PostMapping({"/{username}/candidates/{id}/unsave", "/client/candidates/{id}/unsave"})
    @Transactional
    public String unsaveCandidate(@PathVariable(required = false) String username,
                                  @PathVariable Long id,
                                  @RequestParam(defaultValue = "") String source,
                                  @RequestParam(defaultValue = "") String track,
                                  @RequestParam(defaultValue = "0") int page,
                                  HttpSession session,
                                  RedirectAttributes redirectAttributes) {
        Optional<Client> client = authenticatedClient(session);
        if (client.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, client.get())) {
            return isSavedSource(source)
                    ? redirectToUserPath(client.get(), "/saved")
                    : redirectToCandidateList(client.get(), track, page);
        }

        clientSavedCandidateRepository.deleteByClientIdAndCandidateId(client.get().getId(), id);
        redirectAttributes.addFlashAttribute("message", "Profile removed from saved profiles.");
        if (isSavedSource(source)) {
            return redirectToUserPath(client.get(), "/saved");
        }
        return redirectToCandidateList(client.get(), track, page);
    }

    @GetMapping({"/{username}/saved", "/client/saved"})
    public String savedCandidates(@PathVariable(required = false) String username,
                                  HttpSession session,
                                  Model model) {
        Optional<Client> client = authenticatedClient(session);
        if (client.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, client.get())) {
            return redirectToUserPath(client.get(), "/saved");
        }

        List<SavedCandidateListItem> savedCandidates = clientSavedCandidateRepository
                .findAllByClientIdOrderBySavedAtDesc(client.get().getId())
                .stream()
                .map(saved -> toSavedCandidateListItem(client.get().getId(), saved))
                .flatMap(Optional::stream)
                .toList();
        model.addAttribute("client", client.get());
        model.addAttribute("savedCandidates", savedCandidates);
        return "client/saved";
    }

    @GetMapping({"/{username}/purchases", "/client/purchases"})
    public String purchaseHistory(@PathVariable(required = false) String username,
                                  HttpSession session,
                                  Model model) {
        Optional<Client> client = authenticatedClient(session);
        if (client.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, client.get())) {
            return redirectToUserPath(client.get(), "/purchases");
        }

        List<PurchaseHistoryListItem> purchases = candidatePurchaseRepository
                .findAllByClientIdOrderByViewedAtDesc(client.get().getId())
                .stream()
                .map(this::toPurchaseHistoryListItem)
                .flatMap(Optional::stream)
                .toList();
        model.addAttribute("client", client.get());
        model.addAttribute("purchases", purchases);
        return "client/purchases";
    }

    @GetMapping({"/{username}/account", "/client/account"})
    public String account(@PathVariable(required = false) String username,
                          HttpSession session,
                          Model model) {
        Optional<Client> client = authenticatedClient(session);
        if (client.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, client.get())) {
            return redirectToUserPath(client.get(), "/account");
        }

        model.addAttribute("client", client.get());
        return "client/account";
    }

    @PostMapping({"/{username}/account/email", "/client/account/email"})
    public String updateAccountEmail(@PathVariable(required = false) String username,
                                     @RequestParam String email,
                                     HttpSession session,
                                     RedirectAttributes redirectAttributes) {
        Optional<Client> authenticated = authenticatedClient(session);
        if (authenticated.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, authenticated.get())) {
            return redirectToUserPath(authenticated.get(), "/account");
        }

        String trimmedEmail = email.trim();
        if (trimmedEmail.isBlank() || !EMAIL_PATTERN.matcher(trimmedEmail).matches()) {
            redirectAttributes.addFlashAttribute("error", "A valid email address is required.");
            return redirectToUserPath(authenticated.get(), "/account");
        }
        Optional<Client> clientWithEmail = clientRepository.findByEmailIgnoreCase(trimmedEmail);
        if (clientWithEmail.isPresent() && !clientWithEmail.get().getId().equals(authenticated.get().getId())) {
            redirectAttributes.addFlashAttribute("error", "Email is already registered.");
            return redirectToUserPath(authenticated.get(), "/account");
        }

        Client client = authenticated.get();
        client.setEmail(trimmedEmail);
        client.setEmailVerified(false);
        clientRepository.save(client);
        emailVerificationService.sendVerificationEmail(client);
        session.invalidate();
        logger.info("Client {} updated portal email", client.getId());
        redirectAttributes.addFlashAttribute("message", "Account email updated. Check your email to verify it before signing in again.");
        return "redirect:/login";
    }

    @PostMapping({"/{portalUsername}/account/profile", "/client/account/profile"})
    public String updateAccountProfile(@PathVariable(required = false) String portalUsername,
                                       @RequestParam String name,
                                       @RequestParam String username,
                                       HttpSession session,
                                       RedirectAttributes redirectAttributes) {
        Optional<Client> authenticated = authenticatedClient(session);
        if (authenticated.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(portalUsername, authenticated.get())) {
            return redirectToUserPath(authenticated.get(), "/account");
        }

        String trimmedName = name.trim();
        String trimmedUsername = username.trim();
        if (trimmedName.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "User name is required.");
            return redirectToUserPath(authenticated.get(), "/account");
        }
        if (trimmedUsername.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Username is required.");
            return redirectToUserPath(authenticated.get(), "/account");
        }
        Optional<Client> clientWithUsername = clientRepository.findByUsernameIgnoreCase(trimmedUsername);
        if (clientWithUsername.isPresent() && !clientWithUsername.get().getId().equals(authenticated.get().getId())) {
            redirectAttributes.addFlashAttribute("error", "Username is already taken.");
            return redirectToUserPath(authenticated.get(), "/account");
        }

        Client client = authenticated.get();
        client.setName(trimmedName);
        client.setUsername(trimmedUsername);
        clientRepository.save(client);
        logger.info("Client {} updated portal profile", client.getId());
        redirectAttributes.addFlashAttribute("message", "Profile updated.");
        return redirectToUserPath(client, "/account");
    }

    @PostMapping({"/{username}/account/password", "/client/account/password"})
    public String updateAccountPassword(@PathVariable(required = false) String username,
                                        @RequestParam String currentPassword,
                                        @RequestParam String newPassword,
                                        @RequestParam String confirmPassword,
                                        HttpSession session,
                                        RedirectAttributes redirectAttributes) {
        Optional<Client> authenticated = authenticatedClient(session);
        if (authenticated.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, authenticated.get())) {
            return redirectToUserPath(authenticated.get(), "/account");
        }

        Client client = authenticated.get();
        if (!passwordHashService.matches(currentPassword, client.getPasswordHash())) {
            redirectAttributes.addFlashAttribute("error", "Current password is incorrect.");
            return redirectToUserPath(client, "/account");
        }
        if (!newPassword.equals(confirmPassword)) {
            redirectAttributes.addFlashAttribute("error", "Passwords do not match.");
            return redirectToUserPath(client, "/account");
        }
        if (newPassword.length() < 8) {
            redirectAttributes.addFlashAttribute("error", "Password must be at least 8 characters.");
            return redirectToUserPath(client, "/account");
        }

        client.setPasswordHash(passwordHashService.hash(newPassword));
        clientRepository.save(client);
        logger.info("Client {} changed portal password", client.getId());
        redirectAttributes.addFlashAttribute("message", "Password updated.");
        return redirectToUserPath(client, "/account");
    }

    @GetMapping({"/{username}/candidates/{id}", "/client/candidates/{id}"})
    public String candidateDetail(@PathVariable(required = false) String username,
                                  @PathVariable Long id,
                                  HttpSession session,
                                  Model model,
                                  HttpServletResponse response,
                                  RedirectAttributes redirectAttributes) {
        Optional<Client> client = authenticatedClient(session);
        if (client.isEmpty()) {
            return "redirect:/login";
        }
        if (shouldRedirectToCanonical(username, client.get())) {
            return redirectToUserPath(client.get(), "/candidates/" + id);
        }
        if (!candidateApiService.hasViewedCandidate(client.get().getId(), id)) {
            redirectAttributes.addFlashAttribute("error", "Open this profile before viewing full details.");
            return redirectToUserPath(client.get(), "/candidates");
        }

        Optional<CandidateCV> candidate = candidateApiService.findCandidate(id);
        if (candidate.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return "error/404";
        }

        CandidateCV cv = candidate.get();
        model.addAttribute("client", client.get());
        model.addAttribute("candidate", new CandidateDetailResponse(
                cv.getId(),
                cv.getCandidateName(),
                cv.getEmailAddress(),
                cv.getPhoneNumber(),
                cv.getTrack(),
                cv.getMatchedKeywords(),
                cv.getProcessedAt()));
        return "client/candidate-detail";
    }

    @GetMapping({"/{username}/candidates/{id}/cv", "/client/candidates/{id}/cv"})
    public ResponseEntity<?> downloadCv(@PathVariable(required = false) String username,
                                        @PathVariable Long id,
                                        HttpSession session) {
        Optional<Client> client = authenticatedClient(session);
        if (client.isEmpty()) {
            return ResponseEntity.status(401).body("Sign in before downloading CVs.");
        }
        if (shouldRedirectToCanonical(username, client.get())) {
            return ResponseEntity.status(302)
                    .header(org.springframework.http.HttpHeaders.LOCATION, userPath(client.get(), "/candidates/" + id + "/cv"))
                    .build();
        }

        Optional<CandidateCV> candidate = candidateApiService.findDownloadableCandidate(client.get().getId(), id);
        if (candidateApiService.findCandidate(id).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if (candidate.isEmpty()) {
            return ResponseEntity.status(403).body("Open this profile before downloading the CV.");
        }

        CandidateCV cv = candidate.get();
        return CvDownloadResponseFactory.attachment(cv);
    }

    private Optional<Client> authenticatedClient(HttpSession session) {
        Object clientId = session.getAttribute(CLIENT_ID_SESSION_ATTRIBUTE);
        if (!(clientId instanceof Long id)) {
            return Optional.empty();
        }
        return clientRepository.findById(id);
    }

    private String redirectToUserPath(Client client, String suffix) {
        return "redirect:" + userPath(client, suffix);
    }

    private String userPath(Client client, String suffix) {
        return "/" + pathEncode(client.getUsername()) + suffix;
    }

    private boolean shouldRedirectToCanonical(String username, Client client) {
        return username == null || "client".equalsIgnoreCase(username) || !client.getUsername().equalsIgnoreCase(username);
    }

    private boolean isBareUnknownUsernamePath(String username, HttpServletRequest request) {
        if (username == null || "client".equalsIgnoreCase(username)) {
            return false;
        }
        String requestUri = request.getRequestURI();
        return requestUri != null && requestUri.equals("/" + username);
    }

    private String redirectToCandidateList(Client client, String track, int page) {
        if (track == null || track.isBlank()) {
            return redirectToUserPath(client, "/candidates");
        }
        return redirectToUserPath(client, "/candidates") + "?keyword=" + urlEncode(track) + "&page=" + Math.max(page, 0);
    }

    private String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }

    private String pathEncode(String value) {
        return org.springframework.web.util.UriUtils.encodePathSegment(value, java.nio.charset.StandardCharsets.UTF_8);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private boolean isSavedSource(String source) {
        return SAVED_SOURCE.equals(source);
    }

    private String normalizeSort(String sort) {
        if ("oldest".equals(sort) || "name".equals(sort)) {
            return sort;
        }
        return "newest";
    }

    private Optional<SavedCandidateListItem> toSavedCandidateListItem(Long clientId, ClientSavedCandidate saved) {
        return candidateApiService.findCandidate(saved.getCandidateId())
                .map(candidate -> new SavedCandidateListItem(
                        candidate.getId(),
                        candidateApiService.hasViewedCandidate(clientId, candidate.getId())
                                ? candidate.getCandidateName()
                                : com.cvautomation.web.api.NameMaskingUtil.mask(candidate.getCandidateName()),
                        candidate.getTrack(),
                        candidate.getProcessedAt(),
                        saved.getSavedAt(),
                        candidateApiService.hasViewedCandidate(clientId, candidate.getId())));
    }

    private Optional<PurchaseHistoryListItem> toPurchaseHistoryListItem(CandidatePurchase purchase) {
        return candidateApiService.findCandidate(purchase.getCandidateId())
                .map(candidate -> new PurchaseHistoryListItem(
                        candidate.getId(),
                        candidate.getCandidateName(),
                        candidate.getEmailAddress(),
                        candidate.getPhoneNumber(),
                        candidate.getTrack(),
                        purchase.getViewedAt()));
    }

    public record SavedCandidateListItem(Long candidateId,
                                         String displayName,
                                         String track,
                                         java.time.LocalDateTime processedAt,
                                         java.time.LocalDateTime savedAt,
                                         boolean purchased) {
    }

    public record PurchaseHistoryListItem(Long candidateId,
                                          String candidateName,
                                          String emailAddress,
                                          String phoneNumber,
                                          String track,
                                          java.time.LocalDateTime viewedAt) {
    }
}
