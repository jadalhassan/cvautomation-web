package com.cvautomation.web.services;

import com.cvautomation.web.config.AppProperties;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.model.EmailVerificationToken;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.repository.EmailVerificationTokenRepository;
import com.cvautomation.web.services.mail.GraphOutboundMailClient;
import com.cvautomation.web.services.mail.OutboundMailClient;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailVerificationServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-22T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void sendVerificationPersistsTokenAndSendsEmail() {
        EmailVerificationTokenRepository tokenRepository = mock(EmailVerificationTokenRepository.class);
        OutboundMailClient mailClient = mock(OutboundMailClient.class);
        when(tokenRepository.save(any(EmailVerificationToken.class))).thenAnswer(invocation -> invocation.getArgument(0));
        EmailVerificationService service = service(mock(ClientRepository.class), tokenRepository, mailClient);

        service.sendVerificationEmail(client());

        verify(tokenRepository).save(any(EmailVerificationToken.class));
        verify(mailClient).sendMail(eq("client@example.com"), any(), any());
    }

    @Test
    void validTokenVerifiesClientAndMarksTokenUsed() {
        ClientRepository clientRepository = mock(ClientRepository.class);
        EmailVerificationTokenRepository tokenRepository = mock(EmailVerificationTokenRepository.class);
        EmailVerificationToken token = token(LocalDateTime.now(CLOCK).plusMinutes(10));
        when(tokenRepository.findByToken("valid")).thenReturn(Optional.of(token));
        EmailVerificationService service = service(clientRepository, tokenRepository, mock(OutboundMailClient.class));

        boolean verified = service.verifyEmail("valid");

        assertThat(verified).isTrue();
        assertThat(token.getClient().isEmailVerified()).isTrue();
        assertThat(token.isUsed()).isTrue();
        verify(clientRepository).save(token.getClient());
        verify(tokenRepository).save(token);
    }

    @Test
    void expiredTokenIsRejected() {
        ClientRepository clientRepository = mock(ClientRepository.class);
        EmailVerificationTokenRepository tokenRepository = mock(EmailVerificationTokenRepository.class);
        EmailVerificationToken token = token(LocalDateTime.now(CLOCK).minusMinutes(1));
        when(tokenRepository.findByToken("expired")).thenReturn(Optional.of(token));
        EmailVerificationService service = service(clientRepository, tokenRepository, mock(OutboundMailClient.class));

        boolean verified = service.verifyEmail("expired");

        assertThat(verified).isFalse();
        assertThat(token.getClient().isEmailVerified()).isFalse();
        verify(clientRepository, never()).save(any(Client.class));
    }

    @Test
    void resendSkipsAlreadyVerifiedAccount() {
        EmailVerificationTokenRepository tokenRepository = mock(EmailVerificationTokenRepository.class);
        OutboundMailClient mailClient = mock(OutboundMailClient.class);
        EmailVerificationService service = service(mock(ClientRepository.class), tokenRepository, mailClient);
        Client client = client();
        client.setEmailVerified(true);

        service.resendVerificationEmailIfNeeded(client);

        verify(tokenRepository, never()).save(any(EmailVerificationToken.class));
        verify(mailClient, never()).sendMail(any(), any(), any());
    }

    @Test
    void resendCreatesFreshTokenForUnverifiedAccount() {
        EmailVerificationTokenRepository tokenRepository = mock(EmailVerificationTokenRepository.class);
        OutboundMailClient mailClient = mock(OutboundMailClient.class);
        when(tokenRepository.save(any(EmailVerificationToken.class))).thenAnswer(invocation -> invocation.getArgument(0));
        EmailVerificationService service = service(mock(ClientRepository.class), tokenRepository, mailClient);

        service.resendVerificationEmailIfNeeded(client());

        verify(tokenRepository).save(any(EmailVerificationToken.class));
        verify(mailClient).sendMail(eq("client@example.com"), any(), any());
    }

    private EmailVerificationService service(ClientRepository clientRepository,
                                             EmailVerificationTokenRepository tokenRepository,
                                             OutboundMailClient mailClient) {
        AppProperties properties = new AppProperties();
        properties.setBaseUrl("http://localhost:8080");
        return new EmailVerificationService(
                clientRepository,
                tokenRepository,
                mock(GraphOutboundMailClient.class),
                mailClient,
                properties,
                CLOCK);
    }

    private Client client() {
        Client client = new Client();
        client.setId(42L);
        client.setName("Client");
        client.setEmail("client@example.com");
        client.setEmailVerified(false);
        client.setApiKeyHash("api-key-hash");
        client.setUsername("client");
        client.setPasswordHash("old-password-hash");
        client.setCreatedAt(LocalDateTime.now(CLOCK));
        return client;
    }

    private EmailVerificationToken token(LocalDateTime expiresAt) {
        EmailVerificationToken token = new EmailVerificationToken();
        token.setId(1L);
        token.setClient(client());
        token.setToken("token");
        token.setUsed(false);
        token.setExpiresAt(expiresAt);
        token.setCreatedAt(LocalDateTime.now(CLOCK));
        return token;
    }
}
