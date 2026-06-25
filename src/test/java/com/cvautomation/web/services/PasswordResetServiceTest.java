package com.cvautomation.web.services;

import com.cvautomation.web.config.AppProperties;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.model.PasswordResetToken;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.repository.PasswordResetTokenRepository;
import com.cvautomation.web.security.PasswordHashService;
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

class PasswordResetServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-22T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void resetRequestReturnsSameGenericMessageForRealAndUnknownEmail() {
        ClientRepository clientRepository = mock(ClientRepository.class);
        PasswordResetTokenRepository tokenRepository = mock(PasswordResetTokenRepository.class);
        OutboundMailClient mailClient = mock(OutboundMailClient.class);
        Client client = client();
        when(clientRepository.findByEmailIgnoreCase("client@example.com")).thenReturn(Optional.of(client));
        when(clientRepository.findByEmailIgnoreCase("unknown@example.com")).thenReturn(Optional.empty());
        when(tokenRepository.save(any(PasswordResetToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PasswordResetService service = service(clientRepository, tokenRepository, mock(PasswordHashService.class), mailClient);

        String realResponse = service.requestReset("client@example.com");
        String unknownResponse = service.requestReset("unknown@example.com");

        assertThat(realResponse).isEqualTo(PasswordResetService.GENERIC_RESET_MESSAGE);
        assertThat(unknownResponse).isEqualTo(PasswordResetService.GENERIC_RESET_MESSAGE);
        verify(mailClient).sendMail(eq("client@example.com"), any(), any());
        verify(tokenRepository).save(any(PasswordResetToken.class));
    }

    @Test
    void resetRequestDoesNotSendEmailForUnverifiedClient() {
        ClientRepository clientRepository = mock(ClientRepository.class);
        PasswordResetTokenRepository tokenRepository = mock(PasswordResetTokenRepository.class);
        OutboundMailClient mailClient = mock(OutboundMailClient.class);
        Client client = client();
        client.setEmailVerified(false);
        when(clientRepository.findByEmailIgnoreCase("client@example.com")).thenReturn(Optional.of(client));
        PasswordResetService service = service(clientRepository, tokenRepository, mock(PasswordHashService.class), mailClient);

        String response = service.requestReset("client@example.com");

        assertThat(response).isEqualTo(PasswordResetService.GENERIC_RESET_MESSAGE);
        verify(mailClient, never()).sendMail(any(), any(), any());
        verify(tokenRepository, never()).save(any(PasswordResetToken.class));
    }

    @Test
    void expiredTokenIsRejected() {
        PasswordResetTokenRepository tokenRepository = mock(PasswordResetTokenRepository.class);
        PasswordResetToken token = token(false, LocalDateTime.now(CLOCK).minusMinutes(1));
        when(tokenRepository.findByToken("expired")).thenReturn(Optional.of(token));
        PasswordResetService service = service(mock(ClientRepository.class), tokenRepository, mock(PasswordHashService.class), mock(OutboundMailClient.class));

        PasswordResetService.ResetResult result = service.resetPassword("expired", "new-password", "new-password");

        assertThat(result.success()).isFalse();
        assertThat(result.errorMessage()).isEqualTo(PasswordResetService.INVALID_TOKEN_MESSAGE);
    }

    @Test
    void usedTokenIsRejected() {
        PasswordResetTokenRepository tokenRepository = mock(PasswordResetTokenRepository.class);
        PasswordResetToken token = token(true, LocalDateTime.now(CLOCK).plusMinutes(10));
        when(tokenRepository.findByToken("used")).thenReturn(Optional.of(token));
        PasswordResetService service = service(mock(ClientRepository.class), tokenRepository, mock(PasswordHashService.class), mock(OutboundMailClient.class));

        PasswordResetService.ResetResult result = service.resetPassword("used", "new-password", "new-password");

        assertThat(result.success()).isFalse();
        assertThat(result.errorMessage()).isEqualTo(PasswordResetService.INVALID_TOKEN_MESSAGE);
    }

    @Test
    void mismatchedPasswordsAreRejected() {
        PasswordResetTokenRepository tokenRepository = mock(PasswordResetTokenRepository.class);
        PasswordResetToken token = token(false, LocalDateTime.now(CLOCK).plusMinutes(10));
        when(tokenRepository.findByToken("valid")).thenReturn(Optional.of(token));
        PasswordResetService service = service(mock(ClientRepository.class), tokenRepository, mock(PasswordHashService.class), mock(OutboundMailClient.class));

        PasswordResetService.ResetResult result = service.resetPassword("valid", "new-password", "different-password");

        assertThat(result.success()).isFalse();
        assertThat(result.errorMessage()).isEqualTo(PasswordResetService.PASSWORD_MISMATCH_MESSAGE);
        assertThat(token.isUsed()).isFalse();
        verify(tokenRepository, never()).save(token);
    }

    @Test
    void validTokenUpdatesPasswordHashAndMarksTokenUsed() {
        ClientRepository clientRepository = mock(ClientRepository.class);
        PasswordResetTokenRepository tokenRepository = mock(PasswordResetTokenRepository.class);
        PasswordHashService passwordHashService = mock(PasswordHashService.class);
        PasswordResetToken token = token(false, LocalDateTime.now(CLOCK).plusMinutes(10));
        when(tokenRepository.findByToken("valid")).thenReturn(Optional.of(token));
        when(passwordHashService.hash("new-password")).thenReturn("hashed-password");
        PasswordResetService service = service(clientRepository, tokenRepository, passwordHashService, mock(OutboundMailClient.class));

        PasswordResetService.ResetResult result = service.resetPassword("valid", "new-password", "new-password");

        assertThat(result.success()).isTrue();
        assertThat(token.getClient().getPasswordHash()).isEqualTo("hashed-password");
        assertThat(token.isUsed()).isTrue();
        verify(clientRepository).save(token.getClient());
        verify(tokenRepository).save(token);
    }

    private PasswordResetService service(ClientRepository clientRepository,
                                         PasswordResetTokenRepository tokenRepository,
                                         PasswordHashService passwordHashService,
                                         OutboundMailClient mailClient) {
        AppProperties properties = new AppProperties();
        properties.setBaseUrl("http://localhost:8080");
        return new PasswordResetService(
                clientRepository,
                tokenRepository,
                passwordHashService,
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
        client.setEmailVerified(true);
        client.setApiKeyHash("api-key-hash");
        client.setUsername("client");
        client.setPasswordHash("old-password-hash");
        client.setCreatedAt(LocalDateTime.now(CLOCK));
        return client;
    }

    private PasswordResetToken token(boolean used, LocalDateTime expiresAt) {
        PasswordResetToken token = new PasswordResetToken();
        token.setId(1L);
        token.setClient(client());
        token.setToken("token");
        token.setUsed(used);
        token.setExpiresAt(expiresAt);
        token.setCreatedAt(LocalDateTime.now(CLOCK));
        return token;
    }
}
