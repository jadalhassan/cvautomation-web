package com.cvautomation.web.web;

import com.cvautomation.web.api.CandidateApiController;
import com.cvautomation.web.api.CandidateApiService;
import com.cvautomation.web.api.ClientRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CandidateApiController.class)
@Import(CsrfTokenService.class)
@SuppressWarnings("unused")
class ApiExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CandidateApiService candidateApiService;
    @MockBean
    private ClientRateLimiter clientRateLimiter;

    @Test
    void apiBadRequestReturnsSafeJson() throws Exception {
        mockMvc.perform(get("/api/v1/keywords/search"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid request"))
                .andExpect(content().string(not(org.hamcrest.Matchers.containsString("MissingServletRequestParameterException"))));
    }
}
