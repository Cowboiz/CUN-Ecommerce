package com.cun.ecommerce.identity.internal.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

/**
 * The limits of docs/M2_PLAN.md#5-limits. The values are in application.yml. A limit that would switch the protection off
 * stops the start.
 */
@ConfigurationProperties("cun.identity")
public record IdentityProperties(
        Limit registrationsPerAddress,
        FailedLogins failedLogins,
        PasswordHashing passwordHashing,
        Duration sessionMaxAge) {

    public record Limit(int attempts, Duration window) {
        public Limit {
            Assert.isTrue(attempts > 0, "attempts must be positive");
            Assert.isTrue(window != null && window.toSeconds() > 0, "window must be at least one second");
        }
    }

    public record FailedLogins(Limit perAccountAndAddress, Limit perAccount, Limit perAddress) {
        public FailedLogins {
            Assert.notNull(perAccountAndAddress, "per-account-and-address is missing");
            Assert.notNull(perAccount, "per-account is missing");
            Assert.notNull(perAddress, "per-address is missing");
        }
    }

    /** @param parallel by default the number of processors that Java may use */
    public record PasswordHashing(Integer parallel, Duration maxWait) {
        public PasswordHashing {
            parallel = parallel == null ? Integer.valueOf(Runtime.getRuntime().availableProcessors()) : parallel;
            Assert.isTrue(parallel > 0, "parallel must be positive");
            Assert.isTrue(maxWait != null && !maxWait.isNegative(), "max-wait must not be negative");
        }
    }

    public IdentityProperties {
        Assert.notNull(registrationsPerAddress, "registrations-per-address is missing");
        Assert.notNull(failedLogins, "failed-logins is missing");
        Assert.notNull(passwordHashing, "password-hashing is missing");
        Assert.isTrue(sessionMaxAge != null && sessionMaxAge.isPositive(), "session-max-age must be positive");
    }
}
