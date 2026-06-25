package com.cvautomation.web.api;

import com.cvautomation.web.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ClientRateLimiterTest {

    @Test
    void limitsRequestsWithinWindow() {
        AppProperties properties = new AppProperties();
        properties.getApi().setRateLimitPerMinute(2);
        ClientRateLimiter limiter = new ClientRateLimiter(
                properties,
                Clock.fixed(Instant.parse("2026-06-25T10:00:00Z"), ZoneOffset.UTC));

        assertThat(limiter.isRateLimited(42L)).isFalse();
        assertThat(limiter.isRateLimited(42L)).isFalse();
        assertThat(limiter.isRateLimited(42L)).isTrue();
    }

    @Test
    void disabledLimitNeverRejects() {
        AppProperties properties = new AppProperties();
        properties.getApi().setRateLimitPerMinute(0);
        ClientRateLimiter limiter = new ClientRateLimiter(
                properties,
                Clock.fixed(Instant.parse("2026-06-25T10:00:00Z"), ZoneOffset.UTC));

        assertThat(limiter.isRateLimited(42L)).isFalse();
        assertThat(limiter.isRateLimited(42L)).isFalse();
    }
}
