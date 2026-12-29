package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cun.ecommerce.identity.internal.application.IdentityProperties.Email;
import com.cun.ecommerce.identity.internal.application.IdentityProperties.FailedLogins;
import com.cun.ecommerce.identity.internal.application.IdentityProperties.Limit;
import com.cun.ecommerce.identity.internal.application.IdentityProperties.PasswordHashing;
import com.cun.ecommerce.identity.internal.application.IdentityProperties.PasswordReset;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Which clients share a counter. The counting itself needs a database: RegistrationTests. */
class RegistrationLimitTests {

    @ParameterizedTest
    @CsvSource({
        "203.0.113.7, ::ffff:203.0.113.7",
        "2001:db8:1:2::1, 2001:0DB8:0001:0002:ffff:ffff:ffff:ffff",
        "2001:db8::1, 2001:db8:0:0:1::",
        "fe80::1, fe80::1%eth0",
        "::1, 0:0:0:0:0:0:0:1"
    })
    void oneCounter(String one, String other) {
        assertThat(CounterKey.ofClient(one))
                .isEqualTo(CounterKey.ofClient(other))
                .hasSize(32);
    }

    @ParameterizedTest
    @CsvSource({"203.0.113.7, 203.0.113.8", "2001:db8:1:2::1, 2001:db8:1:3::1", "203.0.113.7, 2001:db8::1"})
    void separateCounters(String one, String other) {
        assertThat(CounterKey.ofClient(one)).isNotEqualTo(CounterKey.ofClient(other));
    }

    /** Refused without asking a name server, and without the value in the message. */
    @ParameterizedTest
    @ValueSource(strings = {"", "localhost", "dead.beef", "example.test", "203.0.113.7, 10.0.0.1", "1:2", "999.1.1.1"})
    void anythingElseIsAnError(String text) {
        assertThatThrownBy(() -> CounterKey.ofClient(text))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Not a network address");
    }

    @Test
    void settingsThatSwitchAProtectionOffAreRefused() {
        var hour = Duration.ofHours(1);
        assertThatThrownBy(() -> new Limit(0, hour)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Limit(10, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Limit(10, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PasswordHashing(0, hour)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PasswordHashing(1, null)).isInstanceOf(IllegalArgumentException.class);
        var limit = new Limit(10, hour);
        var logins = new FailedLogins(limit, limit, limit);
        var hashing = new PasswordHashing(1, hour);
        var reset = new PasswordReset(limit, limit);
        var email = new Email("", "");
        assertThatThrownBy(() -> new IdentityProperties(null, logins, limit, hashing, reset, email, hour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IdentityProperties(limit, null, limit, hashing, reset, email, hour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IdentityProperties(limit, logins, null, hashing, reset, email, hour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IdentityProperties(limit, logins, limit, hashing, null, email, hour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IdentityProperties(limit, logins, limit, hashing, reset, null, hour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PasswordReset(null, limit)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PasswordReset(limit, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> settings(null, hour)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> settings(hashing, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> settings(hashing, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FailedLogins(null, limit, limit)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FailedLogins(limit, null, limit)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FailedLogins(limit, limit, null)).isInstanceOf(IllegalArgumentException.class);
    }

    /** The same address in the three limits of a login gives three different keys, and none is readable. */
    @Test
    void accountsAndPairsHaveTheirOwnCounters() {
        assertThat(CounterKey.ofAccount("an@example.test"))
                .hasSize(32)
                .isNotEqualTo(CounterKey.ofAccount("other@example.test"));
        var pair = CounterKey.ofAccountAndClient("an@example.test", "203.0.113.7");
        assertThat(pair)
                .hasSize(32)
                .isEqualTo(CounterKey.ofAccountAndClient("an@example.test", "::ffff:203.0.113.7"))
                .isNotEqualTo(CounterKey.ofAccountAndClient("an@example.test", "203.0.113.8"))
                .isNotEqualTo(CounterKey.ofAccountAndClient("other@example.test", "203.0.113.7"));
    }

    static IdentityProperties settings(PasswordHashing hashing, Duration sessionMaxAge) {
        var limit = new Limit(10, Duration.ofHours(1));
        return new IdentityProperties(
                limit,
                new FailedLogins(limit, limit, limit),
                limit,
                hashing,
                new PasswordReset(limit, limit),
                new Email("", ""),
                sessionMaxAge);
    }
}
