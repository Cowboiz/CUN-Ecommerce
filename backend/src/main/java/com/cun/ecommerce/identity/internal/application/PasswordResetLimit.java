package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.identity.internal.persistence.AttemptCounter;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Requests for a reset link, per network address (RL-5b) and per account (RL-5c). */
@Component
class PasswordResetLimit {

    static final String ADDRESS = "RESET_ADDRESS";
    static final String ACCOUNT = "RESET_ACCOUNT";

    private final AttemptCounter counter;
    private final EndedWindows endedWindows;
    private final IdentityProperties.PasswordReset limits;

    PasswordResetLimit(AttemptCounter counter, EndedWindows endedWindows, IdentityProperties properties) {
        this.counter = counter;
        this.endedWindows = endedWindows;
        this.limits = properties.passwordReset();
    }

    /** Visible to the client, so it must not depend on the account. */
    void countAddress(String clientAddress) {
        var limit = limits.requestsPerAddress();
        var count = counter.add(ADDRESS, CounterKey.ofClient(clientAddress), limit.attempts(), limit.window());
        if (count.attempts() > limit.attempts()) {
            throw new RateLimitedException(count.untilWindowEnds());
        }
    }

    /** False if the account has had enough emails. Only for the background: the client must not learn this. */
    boolean countAccount(String normalizedEmail) {
        var limit = limits.requestsPerAccount();
        return counter.reserve(ACCOUNT, CounterKey.ofAccount(normalizedEmail), limit.attempts(), limit.window())
                .isPresent();
    }

    @Scheduled(initialDelay = 10, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void deleteEndedWindows() {
        endedWindows.delete(ADDRESS, limits.requestsPerAddress().window());
        endedWindows.delete(ACCOUNT, limits.requestsPerAccount().window());
    }
}
