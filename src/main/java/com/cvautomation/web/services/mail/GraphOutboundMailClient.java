package com.cvautomation.web.services.mail;

import com.cvautomation.web.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.aad.msal4j.ClientCredentialFactory;
import com.microsoft.aad.msal4j.ClientCredentialParameters;
import com.microsoft.aad.msal4j.ConfidentialClientApplication;
import com.microsoft.aad.msal4j.DeviceCodeFlowParameters;
import com.microsoft.aad.msal4j.IAccount;
import com.microsoft.aad.msal4j.IAuthenticationResult;
import com.microsoft.aad.msal4j.ITokenCacheAccessAspect;
import com.microsoft.aad.msal4j.ITokenCacheAccessContext;
import com.microsoft.aad.msal4j.PublicClientApplication;
import com.microsoft.aad.msal4j.SilentParameters;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

@Service
public class GraphOutboundMailClient {

    private static final Logger logger = LoggerFactory.getLogger(GraphOutboundMailClient.class);
    private static final String GRAPH_BASE_URL = "https://graph.microsoft.com/v1.0";
    private static final Path TOKEN_CACHE_PATH = Path.of("data", "graph-msal-web-cache.json");

    private final AppProperties.Mail mailProperties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public GraphOutboundMailClient(AppProperties appProperties) {
        this.mailProperties = appProperties.getMail();
        this.objectMapper = new ObjectMapper();
        this.httpClient = HttpClient.newHttpClient();
    }

    public boolean isMissingConfiguration() {
        return !hasText(mailProperties.getGraph().getClientId());
    }

    public String acquireAccessToken() {
        if (usesClientCredentials()) {
            return acquireAppOnlyAccessToken();
        }

        try {
            PublicClientApplication application = buildApplication();
            Optional<IAuthenticationResult> cachedToken = acquireTokenSilently(application);
            if (cachedToken.isPresent()) {
                logger.info("Using cached Microsoft Graph OAuth token for outbound web mail.");
                return cachedToken.get().accessToken();
            }

            DeviceCodeFlowParameters parameters = DeviceCodeFlowParameters
                    .builder(scopes(), deviceCode -> logger.warn("Microsoft Graph sign-in required: {}", deviceCode.message()))
                    .build();

            return application.acquireToken(parameters).get().accessToken();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Microsoft Graph authentication.", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Microsoft Graph authentication failed: " + e.getCause().getMessage(), e);
        } catch (Exception e) {
            throw new IllegalStateException("Microsoft Graph authentication failed: " + e.getMessage(), e);
        }
    }

    public void sendMail(String accessToken, String recipient, String subject, String body) throws IOException, InterruptedException {
        Map<String, Object> payload = Map.of(
                "message", Map.of(
                        "subject", subject,
                        "body", Map.of("contentType", "Text", "content", body),
                        "toRecipients", new Object[]{
                                Map.of("emailAddress", Map.of("address", recipient))
                        }),
                "saveToSentItems", true);

        HttpRequest request = HttpRequest.newBuilder(URI.create(GRAPH_BASE_URL + mailboxPath() + "/sendMail"))
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("Graph sendMail failed with status " + response.statusCode() + ": " + response.body());
        }
    }

    private String acquireAppOnlyAccessToken() {
        if (!hasText(mailProperties.getUsername())) {
            throw new IllegalStateException("Microsoft Graph app-only auth requires app.mail.username.");
        }
        if (!hasText(mailProperties.getGraph().getTenant())
                || "consumers".equalsIgnoreCase(mailProperties.getGraph().getTenant())
                || "common".equalsIgnoreCase(mailProperties.getGraph().getTenant())) {
            throw new IllegalStateException("Microsoft Graph app-only auth requires a work/school tenant id, not consumers/common.");
        }

        try {
            ConfidentialClientApplication application = ConfidentialClientApplication
                    .builder(
                            mailProperties.getGraph().getClientId(),
                            ClientCredentialFactory.createFromSecret(mailProperties.getGraph().getClientSecret()))
                    .authority("https://login.microsoftonline.com/" + mailProperties.getGraph().getTenant())
                    .build();

            IAuthenticationResult result = application.acquireToken(ClientCredentialParameters
                    .builder(Set.of("https://graph.microsoft.com/.default"))
                    .build()).get();
            return result.accessToken();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while acquiring Microsoft Graph app-only token.", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Microsoft Graph app-only authentication failed: " + e.getCause().getMessage(), e);
        } catch (Exception e) {
            throw new IllegalStateException("Microsoft Graph app-only authentication failed: " + e.getMessage(), e);
        }
    }

    private PublicClientApplication buildApplication() throws Exception {
        return PublicClientApplication.builder(mailProperties.getGraph().getClientId())
                .authority("https://login.microsoftonline.com/" + mailProperties.getGraph().getTenant())
                .setTokenCacheAccessAspect(tokenCacheAccessAspect())
                .build();
    }

    private Optional<IAuthenticationResult> acquireTokenSilently(PublicClientApplication application) {
        try {
            Set<IAccount> accounts = application.getAccounts().get();
            if (accounts.isEmpty()) {
                return Optional.empty();
            }

            IAccount account = findMailboxAccount(accounts).orElseGet(() -> accounts.iterator().next());
            return Optional.of(application.acquireTokenSilently(SilentParameters.builder(scopes(), account).build()).get());
        } catch (Exception e) {
            logger.info("No reusable Microsoft Graph OAuth token found. Device sign-in is required.");
            return Optional.empty();
        }
    }

    private ITokenCacheAccessAspect tokenCacheAccessAspect() {
        return new ITokenCacheAccessAspect() {
            @Override
            public void beforeCacheAccess(ITokenCacheAccessContext context) {
                if (!Files.exists(TOKEN_CACHE_PATH)) {
                    return;
                }
                try {
                    context.tokenCache().deserialize(Files.readString(TOKEN_CACHE_PATH));
                } catch (IOException e) {
                    logger.warn("Could not read Microsoft Graph OAuth token cache: {}", e.getMessage());
                }
            }

            @Override
            public void afterCacheAccess(ITokenCacheAccessContext context) {
                if (!context.hasCacheChanged()) {
                    return;
                }
                try {
                    Files.createDirectories(TOKEN_CACHE_PATH.getParent());
                    Files.writeString(TOKEN_CACHE_PATH, context.tokenCache().serialize());
                } catch (IOException e) {
                    logger.warn("Could not write Microsoft Graph OAuth token cache: {}", e.getMessage());
                }
            }
        };
    }

    private String mailboxPath() {
        if (usesClientCredentials()) {
            return "/users/" + encodePathSegment(mailProperties.getUsername());
        }
        return "/me";
    }

    private Optional<IAccount> findMailboxAccount(Set<IAccount> accounts) {
        if (!hasText(mailProperties.getUsername())) {
            return Optional.empty();
        }
        return accounts.stream()
                .filter(candidate -> candidate.username() != null)
                .filter(candidate -> candidate.username().equalsIgnoreCase(mailProperties.getUsername()))
                .findFirst();
    }

    private Set<String> scopes() {
        return Arrays.stream(mailProperties.getGraph().getScopes().split(","))
                .map(String::trim)
                .filter(this::hasText)
                .collect(Collectors.toSet());
    }

    private String encodePathSegment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private boolean usesClientCredentials() {
        return hasText(mailProperties.getGraph().getClientSecret());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
