package com.cun.ecommerce.identity.internal.application;

import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

/**
 * The limits of docs/M2_PLAN.md#5-limits. The values are in application.yml. A limit that would switch the protection off
 * stops the start.
 */
@ConfigurationProperties("cun.identity")
public record IdentityProperties(
        Limit registrationsPerAddress,
        FailedLogins failedLogins,
        Limit wrongCurrentPasswords,
        PasswordHashing passwordHashing,
        PasswordReset passwordReset,
        Email email,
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

    public record PasswordReset(Limit requestsPerAddress, Limit requestsPerAccount) {
        public PasswordReset {
            Assert.notNull(requestsPerAddress, "requests-per-address is missing");
            Assert.notNull(requestsPerAccount, "requests-per-account is missing");
        }
    }

    /**
     * Both values or none.
     *
     * @param site address of the start page, without a slash at the end
     */
    public record Email(String from, String site) {

        /** A link over plain HTTP would show its token to everybody on the way, except on this computer. */
        private static final Pattern SITE =
                Pattern.compile("https://[A-Za-z0-9.-]+(:[0-9]+)?|http://localhost(:[0-9]+)?");

        public Email {
            Assert.isTrue(StringUtils.hasText(from) == StringUtils.hasText(site), "email needs both from and site");
            Assert.isTrue(
                    !StringUtils.hasText(site) || SITE.matcher(site).matches(),
                    "site must be https://host, or http://localhost, without a path");
        }

        boolean isComplete() {
            return StringUtils.hasText(from);
        }
    }

    public IdentityProperties {
        Assert.notNull(registrationsPerAddress, "registrations-per-address is missing");
        Assert.notNull(failedLogins, "failed-logins is missing");
        Assert.notNull(wrongCurrentPasswords, "wrong-current-passwords is missing");
        Assert.notNull(passwordHashing, "password-hashing is missing");
        Assert.notNull(passwordReset, "password-reset is missing");
        Assert.notNull(email, "email is missing");
        Assert.isTrue(sessionMaxAge != null && sessionMaxAge.isPositive(), "session-max-age must be positive");
    }
}
