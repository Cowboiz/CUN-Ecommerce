package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.LoggableException;
import com.cun.ecommerce.identity.internal.persistence.AttemptCounter;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Registrations per network address (RL-4b). Stored in the database, so a restart does not reset it. */
@Component
class RegistrationLimit {

    static final String SCOPE = "REGISTRATION_ADDRESS";

    private static final int DELETED_AT_ONCE = 1_000;
    private static final int DELETIONS_PER_RUN = 100;
    /** The provider gives a whole /64 network to one connection, so its owner could change the rest at will. */
    private static final int IPV6_NETWORK_BYTES = 8;

    private static final Logger log = LoggerFactory.getLogger(RegistrationLimit.class);

    private final AttemptCounter counter;
    private final IdentityProperties.Limit limit;

    RegistrationLimit(AttemptCounter counter, IdentityProperties properties) {
        this.counter = counter;
        this.limit = properties.registrationsPerAddress();
    }

    /** Counts first and stays counted, whatever happens afterwards. Without the database this fails, and so does the request. */
    void count(String clientAddress) {
        var count = counter.add(SCOPE, keyOf(clientAddress), limit.attempts(), limit.window());
        if (count.attempts() > limit.attempts()) {
            var wait = count.untilWindowEnds();
            throw new RateLimitedException(wait.isPositive() ? wait : Duration.ofSeconds(1));
        }
    }

    @Scheduled(initialDelay = 10, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void deleteEndedWindows() {
        try {
            int run = 0;
            while (run < DELETIONS_PER_RUN
                    && counter.deleteEnded(SCOPE, limit.window(), DELETED_AT_ONCE) == DELETED_AT_ONCE) {
                run++;
            }
        } catch (DataAccessException error) {
            // The next run tries again. Spring would log the exception with its messages.
            log.warn("Ended windows were not deleted", LoggableException.of(error));
        }
    }

    /** The same for every way to write an address. An IPv4 address inside an IPv6 address counts as IPv4. */
    static byte[] keyOf(String clientAddress) {
        try {
            // Otherwise Java would ask a name server.
            if (!clientAddress.matches("[0-9.]+|[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*(%.*)?")) {
                throw new IllegalArgumentException("Not a network address");
            }
            var address =
                    InetAddress.getByName(clientAddress.replaceFirst("%.*", "")).getAddress();
            var counted = address.length == 4 ? address : Arrays.copyOf(address, IPV6_NETWORK_BYTES);
            return MessageDigest.getInstance("SHA-256").digest(counted);
        } catch (UnknownHostException error) {
            throw new IllegalArgumentException("Not a network address");
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
