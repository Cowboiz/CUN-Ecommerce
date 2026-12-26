package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cun.ecommerce.identity.internal.application.IdentityProperties.Limit;
import com.cun.ecommerce.identity.internal.application.IdentityProperties.PasswordHashing;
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
        assertThat(RegistrationLimit.keyOf(one))
                .isEqualTo(RegistrationLimit.keyOf(other))
                .hasSize(32);
    }

    @ParameterizedTest
    @CsvSource({"203.0.113.7, 203.0.113.8", "2001:db8:1:2::1, 2001:db8:1:3::1", "203.0.113.7, 2001:db8::1"})
    void separateCounters(String one, String other) {
        assertThat(RegistrationLimit.keyOf(one)).isNotEqualTo(RegistrationLimit.keyOf(other));
    }

    /** Refused without asking a name server, and without the value in the message. */
    @ParameterizedTest
    @ValueSource(strings = {"", "localhost", "dead.beef", "example.test", "203.0.113.7, 10.0.0.1", "1:2", "999.1.1.1"})
    void anythingElseIsAnError(String text) {
        assertThatThrownBy(() -> RegistrationLimit.keyOf(text))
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
        assertThatThrownBy(() -> new IdentityProperties(null, new PasswordHashing(1, hour)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IdentityProperties(new Limit(10, hour), null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
