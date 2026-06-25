package com.cvautomation.web.services;

import com.cvautomation.web.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class VerificationEmailResendLimiterTest {

    @Test
    void limitsRepeatedEmailRequests() {
        AppProperties properties = new AppProperties();
        properties.getVerification().setResendRateLimitPerHour(1);
        VerificationEmailResendLimiter limiter = new VerificationEmailResendLimiter(
                properties,
                Clock.fixed(Instant.parse("2026-06-25T10:00:00Z"), ZoneOffset.UTC));

        assertThat(limiter.isRateLimited("Client@Example.com")).isFalse();
        assertThat(limiter.isRateLimited(" client@example.com ")).isTrue();
    }
}
