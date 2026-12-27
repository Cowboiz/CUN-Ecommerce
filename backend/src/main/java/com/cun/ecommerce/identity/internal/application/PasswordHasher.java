package com.cun.ecommerce.identity.internal.application;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Calculates and checks password hashes. One calculation keeps a processor busy for a noticeable time, on purpose. So only
 * as many run at once as there are processors (RL-9); the others wait for a short time and are then refused.
 *
 * <p>The only way to bcrypt in the application. An encoder used directly would not count.
 */
@Component
public class PasswordHasher {

    /** Every step doubles the time, for CUN and for somebody who has stolen the hashes. */
    private static final int COST = 12;

    /** Cost 4 is the least that bcrypt allows, 14 takes about a second. A higher COST above needs a higher number here. */
    private static final Pattern STORED = Pattern.compile("\\{bcrypt}\\$2[aby]\\$(0[4-9]|1[0-4])\\$[./0-9A-Za-z]{53}");

    /** Valid, with the usual cost, and belongs to no known password: compared when there is nothing else to compare. */
    static final String MADE_UP_HASH = "{bcrypt}$2a$" + COST + "$" + ".".repeat(53);

    /** Calculated instead of a password that bcrypt would cut or change. It may match; the answer is no in any case. */
    static final String MADE_UP_PASSWORD = "not-the-password-of-anybody";

    private static final Duration RETRY_AFTER = Duration.ofSeconds(5);

    private final PasswordEncoder encoder;
    private final Semaphore calculations;
    private final Duration maxWait;

    @Autowired
    PasswordHasher(IdentityProperties properties) {
        this(
                bcrypt(),
                properties.passwordHashing().parallel(),
                properties.passwordHashing().maxWait());
    }

    /** For tests, which replace the slow calculation. */
    PasswordHasher(PasswordEncoder encoder, int parallel, Duration maxWait) {
        this.encoder = encoder;
        // Fair: whoever waits longest is next. At most the request threads of the server can wait, each for maxWait.
        this.calculations = new Semaphore(parallel, true);
        this.maxWait = maxWait;
    }

    /** With the name of the algorithm in front and a new random salt inside. Expects an accepted password. */
    public String hash(String password) {
        PasswordPolicy.whyImpossible(password).ifPresent(reason -> {
            throw new IllegalArgumentException("The password " + reason);
        });
        return limited(() -> encoder.encode(password));
    }

    /**
     * Always exactly one calculation, so the time does not show what was wrong. False also without a stored value, for one that
     * is not {@linkplain #isReadable readable}, and for a password that cannot belong to any account: bcrypt itself would
     * ignore everything after 72 bytes.
     */
    public boolean matches(String password, String storedHash) {
        var readable = isReadable(storedHash);
        var possible = PasswordPolicy.whyImpossible(password).isEmpty();
        var matches = limited(
                () -> encoder.matches(possible ? password : MADE_UP_PASSWORD, readable ? storedHash : MADE_UP_HASH));
        return matches && readable && possible;
    }

    /**
     * Whether a stored value can be compared at all. Spring throws an exception for a wrong cost, and would calculate for a
     * day with cost 31.
     */
    public static boolean isReadable(String storedHash) {
        return storedHash != null && STORED.matcher(storedHash).matches();
    }

    private static PasswordEncoder bcrypt() {
        return new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(COST)));
    }

    private <T> T limited(Supplier<T> calculation) {
        try {
            if (!calculations.tryAcquire(maxWait.toNanos(), TimeUnit.NANOSECONDS)) {
                throw new RateLimitedException(RETRY_AFTER);
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for a password calculation", error);
        }
        try {
            return calculation.get();
        } finally {
            calculations.release();
        }
    }
}
