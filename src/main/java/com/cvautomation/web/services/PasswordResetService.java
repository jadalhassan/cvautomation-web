package com.cvautomation.web.services;

import com.cvautomation.web.config.AppProperties;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.model.PasswordResetToken;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.repository.PasswordResetTokenRepository;
import com.cvautomation.web.security.PasswordHashService;
import com.cvautomation.web.services.mail.GraphOutboundMailClient;
import com.cvautomation.web.services.mail.OutboundMailClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class PasswordResetService {

    public static final String GENERIC_RESET_MESSAGE = "If that email is registered, a reset link has been sent.";
    public static final String INVALID_TOKEN_MESSAGE = "This reset link is invalid or has expired.";
    public static final String PASSWORD_MISMATCH_MESSAGE = "Passwords do not match.";
    public static final String PASSWORD_LENGTH_MESSAGE = "Password must be at least 8 characters.";

    private static final Logger logger = LoggerFactory.getLogger(PasswordResetService.class);
    private static final Duration TOKEN_TTL = Duration.ofMinutes(30);
    private static final Duration RATE_LIMIT_WINDOW = Duration.ofMinutes(15);
    private static final int RATE_LIMIT_MAX_REQUESTS = 3;

    private final ClientRepository clientRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordHashService passwordHashService;
    private final GraphOutboundMailClient graphMailClient;
    private final OutboundMailClient mailClient;
    private final AppProperties appProperties;
    private final AppProperties.Mail mailProperties;
    private final Clock clock;
    private final ConcurrentMap<String, RateLimitBucket> buckets = new ConcurrentHashMap<>();

    @Autowired
    public PasswordResetService(ClientRepository clientRepository,
                                PasswordResetTokenRepository tokenRepository,
                                PasswordHashService passwordHashService,
                                GraphOutboundMailClient graphMailClient,
                                OutboundMailClient mailClient,
                                AppProperties appProperties) {
        this(clientRepository,
                tokenRepository,
                passwordHashService,
                graphMailClient,
                mailClient,
                appProperties,
                Clock.systemUTC());
    }

    PasswordResetService(ClientRepository clientRepository,
                         PasswordResetTokenRepository tokenRepository,
                         PasswordHashService passwordHashService,
                         GraphOutboundMailClient graphMailClient,
                         OutboundMailClient mailClient,
                         AppProperties appProperties,
                         Clock clock) {
        this.clientRepository = clientRepository;
        this.tokenRepository = tokenRepository;
        this.passwordHashService = passwordHashService;
        this.graphMailClient = graphMailClient;
        this.mailClient = mailClient;
        this.appProperties = appProperties;
        this.mailProperties = appProperties.getMail();
        this.clock = clock;
    }

    @Transactional
    public String requestReset(String email) {
        String normalizedEmail = normalizeEmail(email);
        if (normalizedEmail.isBlank() || !allow(normalizedEmail)) {
            return GENERIC_RESET_MESSAGE;
        }

        Optional<Client> client = clientRepository.findByEmailIgnoreCase(normalizedEmail);
        if (client.isEmpty() || isBlank(client.get().getEmail()) || !client.get().isEmailVerified()) {
            return GENERIC_RESET_MESSAGE;
        }

        PasswordResetToken resetToken = new PasswordResetToken();
        resetToken.setClient(client.get());
        resetToken.setToken(UUID.randomUUID().toString());
        resetToken.setExpiresAt(now().plusMinutes(TOKEN_TTL.toMinutes()));
        resetToken.setUsed(false);
        resetToken.setCreatedAt(now());
        tokenRepository.save(resetToken);

        logger.info("Password reset requested for client id={}", client.get().getId());
        sendResetEmail(client.get(), resetToken.getToken());
        return GENERIC_RESET_MESSAGE;
    }

    public boolean isTokenUsable(String rawToken) {
        return findUsableToken(rawToken).isPresent();
    }

    @Transactional
    public ResetResult resetPassword(String rawToken, String newPassword, String confirmPassword) {
        Optional<PasswordResetToken> resetToken = findUsableToken(rawToken);
        if (resetToken.isEmpty()) {
            return ResetResult.error(INVALID_TOKEN_MESSAGE);
        }
        if (!newPassword.equals(confirmPassword)) {
            return ResetResult.error(PASSWORD_MISMATCH_MESSAGE);
        }
        if (newPassword.length() < 8) {
            return ResetResult.error(PASSWORD_LENGTH_MESSAGE);
        }

        PasswordResetToken token = resetToken.get();
        Client client = token.getClient();
        client.setPasswordHash(passwordHashService.hash(newPassword));
        token.setUsed(true);
        clientRepository.save(client);
        tokenRepository.save(token);
        logger.info("Password reset completed for client id={}", client.getId());
        return ResetResult.ok();
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void cleanupUsedAndExpiredTokens() {
        int deleted = tokenRepository.deleteUsedOrExpired(now());
        if (deleted > 0) {
            logger.info("Deleted {} used or expired password reset tokens", deleted);
        }
    }

    private Optional<PasswordResetToken> findUsableToken(String rawToken) {
        if (isBlank(rawToken)) {
            return Optional.empty();
        }
        return tokenRepository.findByToken(rawToken)
                .filter(token -> !token.isUsed())
                .filter(token -> token.getExpiresAt() != null && token.getExpiresAt().isAfter(now()));
    }

    private void sendResetEmail(Client client, String token) {
        String subject = "Reset your CvAutomation client portal password";
        String body = "Use this link to reset your CvAutomation client portal password:\n\n"
                + buildResetLink(token)
                + "\n\nThis link expires in 30 minutes.";

        if (isGraphProvider()) {
            sendResetEmailViaGraph(client, subject, body);
            return;
        }

        sendResetEmailViaSmtp(client, subject, body);
    }

    private void sendResetEmailViaGraph(Client client, String subject, String body) {
        if (graphMailClient.isMissingConfiguration()) {
            logger.warn("Microsoft Graph outbound mail is not configured - skipping password reset email for client id={}",
                    client.getId());
            return;
        }

        try {
            graphMailClient.sendMail(graphMailClient.acquireAccessToken(), client.getEmail(), subject, body);
            logger.info("Password reset email sent via Microsoft Graph for client id={}", client.getId());
        } catch (Exception e) {
            logger.error("Failed to send password reset email via Microsoft Graph for client id={}: {}",
                    client.getId(), e.getMessage(), e);
        }
    }

    private void sendResetEmailViaSmtp(Client client, String subject, String body) {
        try {
            mailClient.sendMail(client.getEmail(), subject, body);
            logger.info("Password reset email sent for client id={}", client.getId());
        } catch (Exception e) {
            logger.error("Failed to send password reset email for client id={}: {}", client.getId(), e.getMessage(), e);
        }
    }

    private String buildResetLink(String token) {
        return appProperties.getBaseUrl() + "/reset-password?token=" + token;
    }

    private boolean allow(String normalizedEmail) {
        RateLimitBucket bucket = buckets.computeIfAbsent(normalizedEmail, ignored -> new RateLimitBucket(clock.instant(), 0));
        synchronized (bucket) {
            java.time.Instant currentInstant = clock.instant();
            if (!currentInstant.isBefore(bucket.windowStartedAt.plus(RATE_LIMIT_WINDOW))) {
                bucket.windowStartedAt = currentInstant;
                bucket.count = 0;
            }
            if (bucket.count >= RATE_LIMIT_MAX_REQUESTS) {
                return false;
            }
            bucket.count++;
            return true;
        }
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private boolean isGraphProvider() {
        return "graph".equalsIgnoreCase(mailProperties.getProvider());
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    public record ResetResult(boolean success, String errorMessage) {
        public static ResetResult ok() {
            return new ResetResult(true, null);
        }

        public static ResetResult error(String errorMessage) {
            return new ResetResult(false, errorMessage);
        }
    }

    private static class RateLimitBucket {
        private java.time.Instant windowStartedAt;
        private int count;

        private RateLimitBucket(java.time.Instant windowStartedAt, int count) {
            this.windowStartedAt = windowStartedAt;
            this.count = count;
        }
    }
}
