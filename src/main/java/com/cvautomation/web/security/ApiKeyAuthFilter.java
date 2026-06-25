package com.cvautomation.web.security;

import com.cvautomation.web.model.Client;
import com.cvautomation.web.repository.ClientRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

public class ApiKeyAuthFilter extends OncePerRequestFilter {

    public static final String CLIENT_REQUEST_ATTRIBUTE = "client";
    private static final String API_KEY_HEADER = "X-API-Key";
    private static final String INVALID_KEY_RESPONSE = "{\"error\":\"invalid or missing API key\"}";

    private final ClientRepository clientRepository;
    private final ApiKeyService apiKeyService;

    public ApiKeyAuthFilter(ClientRepository clientRepository, ApiKeyService apiKeyService) {
        this.clientRepository = clientRepository;
        this.apiKeyService = apiKeyService;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        String rawKey = request.getHeader(API_KEY_HEADER);
        if (rawKey == null || rawKey.isBlank()) {
            writeUnauthorized(response);
            return;
        }

        Optional<Client> client = clientRepository.findByApiKeyHash(apiKeyService.hash(rawKey));
        if (client.isEmpty()) {
            writeUnauthorized(response);
            return;
        }

        request.setAttribute(CLIENT_REQUEST_ATTRIBUTE, client.get());
        filterChain.doFilter(request, response);
    }

    private void writeUnauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write(INVALID_KEY_RESPONSE);
    }
}
