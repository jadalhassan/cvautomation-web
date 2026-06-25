package com.cvautomation.web.securitytests;

import com.cvautomation.web.model.Client;
import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.security.ApiKeyAuthFilter;
import com.cvautomation.web.security.ApiKeyService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApiKeyAuthFilterTest {

    @Test
    void acceptsValidApiKeyAndAddsClientToRequest() throws Exception {
        ClientRepository clientRepository = mock(ClientRepository.class);
        ApiKeyService apiKeyService = new ApiKeyService();
        Client client = new Client();
        client.setId(10L);
        when(clientRepository.findByApiKeyHash(apiKeyService.hash("valid-key"))).thenReturn(Optional.of(client));

        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(clientRepository, apiKeyService);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-API-Key", "valid-key");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain filterChain = mock(FilterChain.class);

        filter.doFilter(request, response, filterChain);

        assertThat(request.getAttribute(ApiKeyAuthFilter.CLIENT_REQUEST_ATTRIBUTE)).isSameAs(client);
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void rejectsInvalidApiKey() throws Exception {
        ClientRepository clientRepository = mock(ClientRepository.class);
        ApiKeyService apiKeyService = new ApiKeyService();
        when(clientRepository.findByApiKeyHash(apiKeyService.hash("bad-key"))).thenReturn(Optional.empty());

        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(clientRepository, apiKeyService);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-API-Key", "bad-key");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain filterChain = mock(FilterChain.class);

        filter.doFilter(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("invalid or missing API key");
        verify(filterChain, never()).doFilter(request, response);
    }

    @Test
    void rejectsMissingApiKey() throws Exception {
        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(mock(ClientRepository.class), new ApiKeyService());
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain filterChain = mock(FilterChain.class);

        filter.doFilter(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("invalid or missing API key");
        verify(filterChain, never()).doFilter(request, response);
    }
}
