package com.cun.ecommerce.identity.internal.application;

import java.time.Duration;

/** Too many attempts, or the server is too busy. Nothing was done. */
public class RateLimitedException extends RuntimeException {

    private final Duration retryAfter;

    RateLimitedException(Duration retryAfter) {
        super("Retry after " + retryAfter);
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
