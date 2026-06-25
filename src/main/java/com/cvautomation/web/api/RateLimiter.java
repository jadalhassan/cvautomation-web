package com.cvautomation.web.api;

/**
 * Contract for rate limiters used by this web app.
 *
 * <p>The current implementations are intentionally in-memory and single-instance.
 * They reset on application restart and are not shared across multiple web app
 * instances. Replace implementations behind this interface with Redis, Bucket4j,
 * or another distributed limiter before horizontally scaling this app.</p>
 */
public interface RateLimiter<K> {

    boolean isRateLimited(K key);
}
