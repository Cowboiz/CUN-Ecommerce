package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.identity.internal.persistence.AttemptCounter;
import com.cun.ecommerce.identity.internal.persistence.AttemptCounter.Reservation;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Wrong passwords per address, per account, and per both together (RL-3b, RL-2, RL-1). Every attempt is counted before the
 * password is checked, otherwise parallel guesses would pass. Only a correct password gives it back. A crash does not, and
 * neither does a server that is too busy to check.
 */
@Component
class LoginLimit {

    static final String ADDRESS = "LOGIN_ADDRESS";
    static final String ACCOUNT_AND_ADDRESS = "LOGIN_ACCOUNT_AND_ADDRESS";
    static final String ACCOUNT = "LOGIN_ACCOUNT";

    private static final Logger log = LoggerFactory.getLogger(LoginLimit.class);

    private final AttemptCounter counter;
    private final EndedWindows endedWindows;
    private final IdentityProperties.FailedLogins limits;

    LoginLimit(AttemptCounter counter, EndedWindows endedWindows, IdentityProperties properties) {
        this.counter = counter;
        this.endedWindows = endedWindows;
        this.limits = properties.failedLogins();
    }

    record Attempt(Reservation address, Reservation accountAndAddress, Reservation account) {}

    /**
     * Ends at the first refusal. So somebody who has used up their attempts at an account from one address cannot also use up
     * those of the account, which would keep its owner out.
     */
    Attempt reserve(String normalizedEmail, String clientAddress) {
        var address = reserve(ADDRESS, CounterKey.ofClient(clientAddress), limits.perAddress(), clientAddress);
        var both = reserve(
                ACCOUNT_AND_ADDRESS,
                CounterKey.ofAccountAndClient(normalizedEmail, clientAddress),
                limits.perAccountAndAddress(),
                clientAddress);
        var account = reserve(ACCOUNT, CounterKey.ofAccount(normalizedEmail), limits.perAccount(), clientAddress);
        return new Attempt(address, both, account);
    }

    /** The password was correct. Changes only the windows in which this attempt was counted. */
    void passwordWasCorrect(Attempt attempt) {
        counter.forget(attempt.accountAndAddress());
        counter.giveBack(attempt.account());
        counter.giveBack(attempt.address());
    }

    /**
     * After a password reset, so that somebody who has guessed wrongly before can log in. The counters of the account at other
     * addresses cannot be found, because account and address are hashed together. They end by themselves.
     */
    void forget(String normalizedEmail, String clientAddress) {
        counter.delete(ACCOUNT, CounterKey.ofAccount(normalizedEmail));
        counter.delete(ACCOUNT_AND_ADDRESS, CounterKey.ofAccountAndClient(normalizedEmail, clientAddress));
    }

    private Reservation reserve(String scope, byte[] key, IdentityProperties.Limit limit, String clientAddress) {
        return counter.reserve(scope, key, limit.attempts(), limit.window()).orElseThrow(() -> {
            log.atWarn()
                    .addKeyValue("limit", scope)
                    .addKeyValue("clientAddress", clientAddress)
                    .log("Login refused: too many attempts");
            return new RateLimitedException(counter.untilWindowEnds(scope, key, limit.window()));
        });
    }

    @Scheduled(initialDelay = 10, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void deleteEndedWindows() {
        endedWindows.delete(ADDRESS, limits.perAddress().window());
        endedWindows.delete(ACCOUNT_AND_ADDRESS, limits.perAccountAndAddress().window());
        endedWindows.delete(ACCOUNT, limits.perAccount().window());
    }
}
