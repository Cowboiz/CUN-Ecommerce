package com.cun.ecommerce.identity.internal.application;

import java.time.Duration;

/** Too many attempts, or the server is too busy. Nothing was done. */
public class RateLimitedException extends RuntimeException {

    private final Duration retryAfter;

    /** At least one second: the window may have ended since the attempt was refused. */
    RateLimitedException(Duration wait) {
        this.retryAfter = wait.toSeconds() > 0 ? wait : Duration.ofSeconds(1);
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
