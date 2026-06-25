package com.cvautomation.web.web;

import com.cvautomation.web.config.AppProperties;
import com.cvautomation.web.model.AdminUser;
import com.cvautomation.web.model.CandidateCV;
import com.cvautomation.web.model.CandidatePurchase;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.repository.CVRepository;
import com.cvautomation.web.repository.AdminUserRepository;
import com.cvautomation.web.repository.CandidatePurchaseRepository;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.repository.ClientSavedCandidateRepository;
import com.cvautomation.web.repository.EmailVerificationTokenRepository;
import com.cvautomation.web.repository.PasswordResetTokenRepository;
import com.cvautomation.web.security.ApiKeyService;
import com.cvautomation.web.security.PasswordHashService;
import com.cvautomation.web.services.EmailVerificationService;
import com.cvautomation.web.util.CvDownloadResponseFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private static final Logger logger = LoggerFactory.getLogger(AdminController.class);
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final ClientRepository clientRepository;
    private final CandidatePurchaseRepository candidatePurchaseRepository;
    private final ClientSavedCandidateRepository clientSavedCandidateRepository;
    private final CVRepository cvRepository;
    private final AdminUserRepository adminUserRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final ApiKeyService apiKeyService;
    private final PasswordHashService passwordHashService;
    private final EmailVerificationService emailVerificationService;
    private final AdminAuthenticationService adminAuthenticationService;
    private final AppProperties properties;

    public AdminController(ClientRepository clientRepository,
                           CandidatePurchaseRepository candidatePurchaseRepository,
                           ClientSavedCandidateRepository clientSavedCandidateRepository,
                           CVRepository cvRepository,
                           AdminUserRepository adminUserRepository,
                           PasswordResetTokenRepository passwordResetTokenRepository,
                           EmailVerificationTokenRepository emailVerificationTokenRepository,
                           ApiKeyService apiKeyService,
                           PasswordHashService passwordHashService,
                           EmailVerificationService emailVerificationService,
                           AdminAuthenticationService adminAuthenticationService,
                           AppProperties properties) {
        this.clientRepository = clientRepository;
        this.candidatePurchaseRepository = candidatePurchaseRepository;
        this.clientSavedCandidateRepository = clientSavedCandidateRepository;
        this.cvRepository = cvRepository;
        this.adminUserRepository = adminUserRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.emailVerificationTokenRepository = emailVerificationTokenRepository;
        this.apiKeyService = apiKeyService;
        this.passwordHashService = passwordHashService;
        this.emailVerificationService = emailVerificationService;
        this.adminAuthenticationService = adminAuthenticationService;
        this.properties = properties;
    }

    @GetMapping
    public String adminHome() {
        return "redirect:/admin/users";
    }

    @GetMapping("/login")
    public String login() {
        return "redirect:/login";
    }

    @PostMapping("/login")
    public String login(@RequestParam String username,
                        @RequestParam String password,
                        HttpServletRequest request,
                        RedirectAttributes redirectAttributes) {
        if (!adminAuthenticationService.matchesCredentials(username, password)) {
            redirectAttributes.addFlashAttribute("error", "Invalid username or password.");
            return "redirect:/login";
        }

        request.changeSessionId();
        HttpSession session = request.getSession();
        session.setAttribute(AdminAuthInterceptor.ADMIN_SESSION_ATTRIBUTE, true);
        logger.info("Console user {} signed in", username);
        return "redirect:/admin/users";
    }

    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }

    @GetMapping("/users")
    public String clients(Model model) {
        List<ClientListItem> clients = clientRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(client -> new ClientListItem(
                        client.getId(),
                        client.getName(),
                        client.getEmail(),
                        client.getUsername(),
                        maskHash(client.getApiKeyHash()),
                        client.getCreatedAt()))
                .toList();
        model.addAttribute("clients", clients);
        return "admin/clients";
    }

    @GetMapping("/change-password")
    public String changePassword() {
        return "admin/change-password";
    }

    @PostMapping("/change-password")
    public String changePassword(@RequestParam String currentPassword,
                                 @RequestParam String newPassword,
                                 @RequestParam String confirmPassword,
                                 RedirectAttributes redirectAttributes) {
        if (adminPasswordDoesNotMatch(currentPassword)) {
            redirectAttributes.addFlashAttribute("error", "Current password is incorrect.");
            return "redirect:/admin/change-password";
        }
        if (!newPassword.equals(confirmPassword)) {
            redirectAttributes.addFlashAttribute("error", "Passwords do not match.");
            return "redirect:/admin/change-password";
        }
        if (newPassword.length() < 8) {
            redirectAttributes.addFlashAttribute("error", "Password must be at least 8 characters.");
            return "redirect:/admin/change-password";
        }

        AdminUser adminUser = adminUserRepository.findFirstByOrderByIdAsc().orElseGet(() -> {
            AdminUser created = new AdminUser();
            created.setUsername(properties.getAdmin().getUsername());
            created.setCreatedAt(LocalDateTime.now());
            return created;
        });
        adminUser.setPasswordHash(passwordHashService.hash(newPassword));
        adminUser.setUpdatedAt(LocalDateTime.now());
        adminUserRepository.save(adminUser);

        logger.info("Console password changed for user id={}", adminUser.getId());
        redirectAttributes.addFlashAttribute("message", "Password updated.");
        return "redirect:/admin/change-password";
    }

    @GetMapping("/users/new")
    public String newClient() {
        return "admin/new-client";
    }

    @PostMapping("/users")
    public String createClient(@RequestParam String name,
                               @RequestParam String email,
                               @RequestParam String username,
                               @RequestParam String password,
                               RedirectAttributes redirectAttributes) {
        String trimmedName = name.trim();
        String trimmedEmail = email.trim();
        String trimmedUsername = username.trim();
        if (trimmedName.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "User name is required.");
            return "redirect:/admin/users/new";
        }
        if (invalidEmail(trimmedEmail)) {
            redirectAttributes.addFlashAttribute("error", "A valid email address is required.");
            return "redirect:/admin/users/new";
        }
        if (trimmedUsername.isBlank() || password.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Username and password are required.");
            return "redirect:/admin/users/new";
        }
        if (clientRepository.existsByEmailIgnoreCase(trimmedEmail)) {
            redirectAttributes.addFlashAttribute("error", "Email is already registered.");
            return "redirect:/admin/users/new";
        }
        if (clientRepository.existsByUsernameIgnoreCase(trimmedUsername)) {
            redirectAttributes.addFlashAttribute("error", "Username is already taken.");
            return "redirect:/admin/users/new";
        }

        String rawKey = apiKeyService.generateRawKey();

        Client client = new Client();
        client.setName(trimmedName);
        client.setEmail(trimmedEmail);
        client.setEmailVerified(false);
        client.setUsername(trimmedUsername);
        client.setPasswordHash(passwordHashService.hash(password));
        client.setApiKeyHash(apiKeyService.hash(rawKey));
        client.setCreatedAt(LocalDateTime.now());
        Client saved = clientRepository.save(client);

        emailVerificationService.sendVerificationEmail(saved);
        logger.info("Created API account {}", saved.getId());
        redirectAttributes.addFlashAttribute("clientName", saved.getName());
        redirectAttributes.addFlashAttribute("rawApiKey", rawKey);
        return "redirect:/admin/users/created";
    }

    @GetMapping("/users/{id}/edit")
    public String editClient(@PathVariable Long id,
                             Model model,
                             RedirectAttributes redirectAttributes) {
        Optional<Client> client = clientRepository.findById(id);
        if (client.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Account not found.");
            return "redirect:/admin/users";
        }

        model.addAttribute("client", client.get());
        return "admin/edit-client";
    }

    @PostMapping("/users/{id}/edit")
    public String updateClient(@PathVariable Long id,
                               @RequestParam String name,
                               @RequestParam String email,
                               @RequestParam String username,
                               @RequestParam(defaultValue = "") String newPassword,
                               @RequestParam(defaultValue = "") String confirmPassword,
                               RedirectAttributes redirectAttributes) {
        Optional<Client> existingClient = clientRepository.findById(id);
        if (existingClient.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Account not found.");
            return "redirect:/admin/users";
        }

        String trimmedName = name.trim();
        String trimmedEmail = email.trim();
        String trimmedUsername = username.trim();
        if (trimmedName.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "User name is required.");
            return redirectToClientEdit(id);
        }
        if (invalidEmail(trimmedEmail)) {
            redirectAttributes.addFlashAttribute("error", "A valid email address is required.");
            return redirectToClientEdit(id);
        }
        if (trimmedUsername.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Username is required.");
            return redirectToClientEdit(id);
        }
        Optional<Client> clientWithEmail = clientRepository.findByEmailIgnoreCase(trimmedEmail);
        if (clientWithEmail.isPresent() && !clientWithEmail.get().getId().equals(id)) {
            redirectAttributes.addFlashAttribute("error", "Email is already registered.");
            return redirectToClientEdit(id);
        }
        Optional<Client> clientWithUsername = clientRepository.findByUsernameIgnoreCase(trimmedUsername);
        if (clientWithUsername.isPresent() && !clientWithUsername.get().getId().equals(id)) {
            redirectAttributes.addFlashAttribute("error", "Username is already taken.");
            return redirectToClientEdit(id);
        }
        if (!newPassword.isBlank() || !confirmPassword.isBlank()) {
            if (!newPassword.equals(confirmPassword)) {
                redirectAttributes.addFlashAttribute("error", "Passwords do not match.");
                return redirectToClientEdit(id);
            }
            if (newPassword.length() < 8) {
                redirectAttributes.addFlashAttribute("error", "Password must be at least 8 characters.");
                return redirectToClientEdit(id);
            }
        }

        Client client = existingClient.get();
        boolean emailChanged = !client.getEmail().equalsIgnoreCase(trimmedEmail);
        client.setName(trimmedName);
        client.setEmail(trimmedEmail);
        if (emailChanged) {
            client.setEmailVerified(false);
        }
        client.setUsername(trimmedUsername);
        if (!newPassword.isBlank()) {
            client.setPasswordHash(passwordHashService.hash(newPassword));
        }
        Client saved = clientRepository.save(client);
        if (emailChanged) {
            emailVerificationService.sendVerificationEmail(saved);
        }

        logger.info("Updated account {}", id);
        redirectAttributes.addFlashAttribute("message", "Account updated.");
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/api-key")
    public String resetClientApiKey(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        Client client = clientRepository.findById(id).orElse(null);
        if (client == null) {
            redirectAttributes.addFlashAttribute("error", "Account not found.");
            return "redirect:/admin/users";
        }

        String rawKey = apiKeyService.generateRawKey();
        client.setApiKeyHash(apiKeyService.hash(rawKey));
        clientRepository.save(client);

        logger.info("Reset API key for account {}", id);
        redirectAttributes.addFlashAttribute("clientName", client.getName());
        redirectAttributes.addFlashAttribute("rawApiKey", rawKey);
        return "redirect:/admin/users/created";
    }

    @PostMapping("/users/{id}/delete")
    @Transactional
    public String deleteClient(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        Client client = clientRepository.findById(id).orElse(null);
        if (client == null) {
            redirectAttributes.addFlashAttribute("error", "Account not found.");
            return "redirect:/admin/users";
        }

        clientSavedCandidateRepository.deleteByClientId(id);
        candidatePurchaseRepository.deleteByClientId(id);
        passwordResetTokenRepository.deleteByClientId(id);
        emailVerificationTokenRepository.deleteByClientId(id);
        clientRepository.delete(client);
        logger.info("Deleted account {}", id);
        redirectAttributes.addFlashAttribute("message", "Account deleted.");
        return "redirect:/admin/users";
    }

    @GetMapping("/users/created")
    public String clientCreated(Model model) {
        if (!model.containsAttribute("rawApiKey")) {
            return "redirect:/admin/users";
        }
        return "admin/client-created";
    }

    @GetMapping("/purchases")
    public String purchases(Model model) {
        List<PurchaseListItem> purchases = candidatePurchaseRepository.findAllByOrderByViewedAtDesc()
                .stream()
                .map(this::toPurchaseListItem)
                .toList();
        model.addAttribute("purchases", purchases);
        return "admin/purchases";
    }

    @GetMapping("/password-resets")
    public String passwordResetStats(Model model) {
        LocalDateTime now = LocalDateTime.now();
        model.addAttribute("stats", new PasswordResetStats(
                passwordResetTokenRepository.countActive(now),
                passwordResetTokenRepository.countExpiredUnused(now),
                passwordResetTokenRepository.countByUsedTrue()));
        return "admin/password-resets";
    }

    @GetMapping("/candidates")
    public String candidates(Model model) {
        List<CandidateListItem> candidates = cvRepository.findAllByOrderByProcessedAtDesc()
                .stream()
                .map(candidate -> new CandidateListItem(
                        candidate.getId(),
                        candidate.getCandidateName(),
                        candidate.getEmailAddress(),
                        candidate.getPhoneNumber(),
                        candidate.getTrack(),
                        candidate.getFileName(),
                        candidate.getProcessedAt(),
                        Boolean.TRUE.equals(candidate.getDuplicateStatus())))
                .toList();
        model.addAttribute("candidates", candidates);
        return "admin/candidates";
    }

    @GetMapping("/candidates/{id}/cv")
    public ResponseEntity<?> downloadCandidateCv(@PathVariable Long id) {
        CandidateCV candidate = cvRepository.findById(id).orElse(null);
        if (candidate == null) {
            return ResponseEntity.notFound().build();
        }

        return CvDownloadResponseFactory.attachment(candidate);
    }

    private PurchaseListItem toPurchaseListItem(CandidatePurchase purchase) {
        Client client = clientRepository.findById(purchase.getClientId()).orElse(null);
        CandidateCV candidate = cvRepository.findById(purchase.getCandidateId()).orElse(null);
        return new PurchaseListItem(
                purchase.getId(),
                client == null ? "Unknown user" : client.getName(),
                candidate == null ? "Unknown candidate" : candidate.getCandidateName(),
                candidate == null ? "" : candidate.getTrack(),
                purchase.getViewedAt());
    }

    private String maskHash(String apiKeyHash) {
        if (apiKeyHash == null || apiKeyHash.length() < 4) {
            return "****";
        }
        return "****" + apiKeyHash.substring(apiKeyHash.length() - 4);
    }

    private boolean invalidEmail(String email) {
        return email == null || email.isBlank() || !EMAIL_PATTERN.matcher(email).matches();
    }

    private boolean adminPasswordDoesNotMatch(String password) {
        return !adminAuthenticationService.passwordMatches(password);
    }

    private String redirectToClientEdit(Long id) {
        return "redirect:/admin/users/%d/edit".formatted(id);
    }

    public record ClientListItem(Long id,
                                 String name,
                                 String email,
                                 String username,
                                 String maskedApiKey,
                                 LocalDateTime createdAt) {
    }

    public record CandidateListItem(Long id,
                                    String candidateName,
                                    String emailAddress,
                                    String phoneNumber,
                                    String track,
                                    String fileName,
                                    LocalDateTime processedAt,
                                    boolean duplicate) {
    }

    public record PurchaseListItem(Long id,
                                   String clientName,
                                   String candidateName,
                                   String track,
                                   LocalDateTime viewedAt) {
    }

    public record PasswordResetStats(long active, long expired, long used) {
    }
}
