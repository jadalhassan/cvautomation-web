package com.cvautomation.web.services;

import com.cvautomation.web.config.AppProperties;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.model.EmailVerificationToken;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.repository.EmailVerificationTokenRepository;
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

@Service
public class EmailVerificationService {

    public static final String INVALID_TOKEN_MESSAGE = "This verification link is invalid or has expired.";

    private static final Logger logger = LoggerFactory.getLogger(EmailVerificationService.class);
    private static final Duration TOKEN_TTL = Duration.ofHours(24);

    private final ClientRepository clientRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final GraphOutboundMailClient graphMailClient;
    private final OutboundMailClient mailClient;
    private final AppProperties appProperties;
    private final AppProperties.Mail mailProperties;
    private final Clock clock;

    @Autowired
    public EmailVerificationService(ClientRepository clientRepository,
                                    EmailVerificationTokenRepository tokenRepository,
                                    GraphOutboundMailClient graphMailClient,
                                    OutboundMailClient mailClient,
                                    AppProperties appProperties) {
        this(clientRepository, tokenRepository, graphMailClient, mailClient, appProperties, Clock.systemUTC());
    }

    EmailVerificationService(ClientRepository clientRepository,
                             EmailVerificationTokenRepository tokenRepository,
                             GraphOutboundMailClient graphMailClient,
                             OutboundMailClient mailClient,
                             AppProperties appProperties,
                             Clock clock) {
        this.clientRepository = clientRepository;
        this.tokenRepository = tokenRepository;
        this.graphMailClient = graphMailClient;
        this.mailClient = mailClient;
        this.appProperties = appProperties;
        this.mailProperties = appProperties.getMail();
        this.clock = clock;
    }

    @Transactional
    public void sendVerificationEmail(Client client) {
        if (client == null || isBlank(client.getEmail())) {
            return;
        }

        EmailVerificationToken verificationToken = new EmailVerificationToken();
        verificationToken.setClient(client);
        verificationToken.setToken(UUID.randomUUID().toString());
        verificationToken.setExpiresAt(now().plusHours(TOKEN_TTL.toHours()));
        verificationToken.setUsed(false);
        verificationToken.setCreatedAt(now());
        tokenRepository.save(verificationToken);

        String subject = "Verify your CvAutomation client portal email";
        String body = "Verify your CvAutomation client portal email address using this link:\n\n"
                + buildVerificationLink(verificationToken.getToken())
                + "\n\nThis link expires in 24 hours.";

        logger.info("Email verification requested for client id={}", client.getId());
        if (isGraphProvider()) {
            sendViaGraph(client, subject, body);
            return;
        }
        sendViaSmtp(client, subject, body);
    }

    @Transactional
    public void resendVerificationEmailIfNeeded(Client client) {
        if (client == null || client.isEmailVerified()) {
            return;
        }
        sendVerificationEmail(client);
    }

    @Transactional
    public boolean verifyEmail(String rawToken) {
        Optional<EmailVerificationToken> verificationToken = findUsableToken(rawToken);
        if (verificationToken.isEmpty()) {
            return false;
        }

        EmailVerificationToken token = verificationToken.get();
        Client client = token.getClient();
        client.setEmailVerified(true);
        token.setUsed(true);
        clientRepository.save(client);
        tokenRepository.save(token);
        logger.info("Email verified for client id={}", client.getId());
        return true;
    }

    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void cleanupUsedAndExpiredTokens() {
        int deleted = tokenRepository.deleteUsedOrExpired(now());
        if (deleted > 0) {
            logger.info("Deleted {} used or expired email verification tokens", deleted);
        }
    }

    private Optional<EmailVerificationToken> findUsableToken(String rawToken) {
        if (isBlank(rawToken)) {
            return Optional.empty();
        }
        return tokenRepository.findByToken(rawToken)
                .filter(token -> !token.isUsed())
                .filter(token -> token.getExpiresAt() != null && token.getExpiresAt().isAfter(now()));
    }

    private void sendViaSmtp(Client client, String subject, String body) {
        try {
            mailClient.sendMail(client.getEmail(), subject, body);
            logger.info("Email verification sent for client id={}", client.getId());
        } catch (Exception e) {
            logger.error("Failed to send email verification for client id={}: {}", client.getId(), e.getMessage(), e);
        }
    }

    private void sendViaGraph(Client client, String subject, String body) {
        if (graphMailClient.isMissingConfiguration()) {
            logger.warn("Microsoft Graph outbound mail is not configured - skipping email verification for client id={}",
                    client.getId());
            return;
        }

        try {
            graphMailClient.sendMail(graphMailClient.acquireAccessToken(), client.getEmail(), subject, body);
            logger.info("Email verification sent via Microsoft Graph for client id={}", client.getId());
        } catch (Exception e) {
            logger.error("Failed to send email verification via Microsoft Graph for client id={}: {}",
                    client.getId(), e.getMessage(), e);
        }
    }

    private String buildVerificationLink(String token) {
        return appProperties.getBaseUrl() + "/verify-email?token=" + token;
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
}
