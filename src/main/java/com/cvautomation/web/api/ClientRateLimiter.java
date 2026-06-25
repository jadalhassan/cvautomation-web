package com.cvautomation.web.api;

import com.cvautomation.web.config.AppProperties;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class ClientRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final AppProperties properties;
    private final Clock clock;
    private final ConcurrentMap<Long, RateLimitBucket> buckets = new ConcurrentHashMap<>();

    public ClientRateLimiter(AppProperties properties) {
        this.properties = properties;
        this.clock = Clock.systemUTC();
    }

    public boolean isRateLimited(Long clientId) {
        int limit = properties.getApi().getRateLimitPerMinute();
        if (limit <= 0) {
            return false;
        }

        // In-memory limiting is intentionally simple for this project timeline.
        // Buckets reset on application restart and are not shared between instances.
        RateLimitBucket bucket = buckets.computeIfAbsent(clientId, ignored -> new RateLimitBucket(clock.instant(), 0));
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

    private static class RateLimitBucket {
        private Instant windowStartedAt;
        private int count;

        private RateLimitBucket(Instant windowStartedAt, int count) {
            this.windowStartedAt = windowStartedAt;
            this.count = count;
        }
    }
}
