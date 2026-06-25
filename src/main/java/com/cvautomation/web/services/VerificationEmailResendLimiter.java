package com.cvautomation.web.services;

import com.cvautomation.web.api.RateLimiter;
import com.cvautomation.web.config.AppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class VerificationEmailResendLimiter implements RateLimiter<String> {

    private static final Duration WINDOW = Duration.ofHours(1);

    private final AppProperties properties;
    private final Clock clock;
    private final ConcurrentMap<String, RateLimitBucket> buckets = new ConcurrentHashMap<>();

    @Autowired
    public VerificationEmailResendLimiter(AppProperties properties) {
        this(properties, Clock.systemUTC());
    }

    VerificationEmailResendLimiter(AppProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public boolean isRateLimited(String key) {
        int limit = properties.getVerification().getResendRateLimitPerHour();
        if (limit <= 0) {
            return false;
        }

        String normalizedKey = normalize(key);
        RateLimitBucket bucket = buckets.computeIfAbsent(normalizedKey, ignored -> new RateLimitBucket(clock.instant(), 0));
        synchronized (bucket) {
            Instant now = clock.instant();
            if (!now.isBefore(bucket.windowStartedAt.plus(WINDOW))) {
                bucket.windowStartedAt = now;
                bucket.count = 0;
            }
            if (bucket.count >= limit) {
                return true;
            }
            bucket.count++;
            return false;
        }
    }

    private String normalize(String key) {
        if (key == null || key.isBlank()) {
            return "blank";
        }
        return key.trim().toLowerCase(Locale.ROOT);
    }

    private static class RateLimitBucket {
        private Instant windowStartedAt;
        private int count;

        private RateLimitBucket(Instant windowStartedAt, int count) {
            this.windowStartedAt = windowStartedAt;
            this.count = count;
        }
    }
}
