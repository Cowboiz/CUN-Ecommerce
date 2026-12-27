package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.identity.internal.persistence.AttemptCounter;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Registrations per network address (RL-4b). Stored in the database, so a restart does not reset it. */
@Component
class RegistrationLimit {

    static final String SCOPE = "REGISTRATION_ADDRESS";

    private final AttemptCounter counter;
    private final EndedWindows endedWindows;
    private final IdentityProperties.Limit limit;

    RegistrationLimit(AttemptCounter counter, EndedWindows endedWindows, IdentityProperties properties) {
        this.counter = counter;
        this.endedWindows = endedWindows;
        this.limit = properties.registrationsPerAddress();
    }

    /** Counts first and stays counted, whatever happens afterwards. Without the database this fails, and so does the request. */
    void count(String clientAddress) {
        var count = counter.add(SCOPE, CounterKey.ofClient(clientAddress), limit.attempts(), limit.window());
        if (count.attempts() > limit.attempts()) {
            throw new RateLimitedException(count.untilWindowEnds());
        }
    }

    @Scheduled(initialDelay = 10, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void deleteEndedWindows() {
        endedWindows.delete(SCOPE, limit.window());
    }
}
