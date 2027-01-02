package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.identity.internal.persistence.AttemptCounter;
import com.cun.ecommerce.identity.internal.persistence.AttemptCounter.Reservation;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Wrong current passwords per account (RL-7), against somebody at an open session who guesses. Counted before the password is
 * checked, as in {@link LoginLimit}.
 */
@Component
class PasswordChangeLimit {

    static final String ACCOUNT = "PASSWORD_CHANGE_ACCOUNT";

    private static final Logger log = LoggerFactory.getLogger(PasswordChangeLimit.class);

    private final AttemptCounter counter;
    private final EndedWindows endedWindows;
    private final IdentityProperties.Limit limit;

    PasswordChangeLimit(AttemptCounter counter, EndedWindows endedWindows, IdentityProperties properties) {
        this.counter = counter;
        this.endedWindows = endedWindows;
        this.limit = properties.wrongCurrentPasswords();
    }

    Reservation reserve(String normalizedEmail) {
        var key = CounterKey.ofAccount(normalizedEmail);
        return counter.reserve(ACCOUNT, key, limit.attempts(), limit.window()).orElseThrow(() -> {
            log.atWarn().addKeyValue("limit", ACCOUNT).log("Password change refused: too many attempts");
            return new RateLimitedException(counter.untilWindowEnds(ACCOUNT, key, limit.window()));
        });
    }

    /** Changes only the window in which this attempt was counted. */
    void passwordWasCorrect(Reservation attempt) {
        counter.giveBack(attempt);
    }

    /** After a password reset. */
    void forget(String normalizedEmail) {
        counter.delete(ACCOUNT, CounterKey.ofAccount(normalizedEmail));
    }

    @Scheduled(initialDelay = 10, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void deleteEndedWindows() {
        endedWindows.delete(ACCOUNT, limit.window());
    }
}
