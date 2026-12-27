package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.cun.ecommerce.identity.internal.application.InvalidCredentialsException;
import com.cun.fixture.Browser;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Who may log in, also when the account changes during the calculation of the password. */
@ExtendWith(OutputCaptureExtension.class)
@Tag("database")
class LoginTests extends LoginTestBase {

    @Autowired
    HikariDataSource pool;

    @Test
    void ownerLogsIn() {
        var answer = browser.login("  AN@Example.TEST ", PASSWORD);

        assertLoggedIn(answer);
        assertThat(answer.json())
                .containsEntry("id", account.toString())
                .containsEntry("email", EMAIL)
                .containsEntry("displayName", "An")
                .containsEntry("roles", List.of("CUSTOMER"));
        assertThat(answer.headers().getFirst(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        assertThat(browser.me().json()).isEqualTo(answer.json());
    }

    /** ID-03: the same password typed on another keyboard, 72 bytes, and spaces. */
    @Test
    void passwordIsComparedInItsNormalFormAndWithoutACut() {
        var composed = "tiếng-việt-dẹp-lắm";
        var separate = "tie\u0302\u0301ng-vie\u0323\u0302t-de\u0323p-la\u0306\u0301m";
        changePassword(hash(composed));
        assertLoggedIn(browser.login(EMAIL, composed));
        assertLoggedIn(browser.login(EMAIL, separate));
        assertRefused(browser.login(EMAIL, composed + " "), 401, "INVALID_CREDENTIALS");

        var longest = "ế".repeat(24);
        changePassword(hash(longest));
        assertLoggedIn(browser.login(EMAIL, longest));
        assertThat(browser.login(EMAIL, longest + "x").status()).isEqualTo(400);

        // Older than the present rule for new passwords.
        changePassword(hash(" short "));
        assertLoggedIn(browser.login(EMAIL, " short "));
        assertRefused(browser.login(EMAIL, "short"), 401, "INVALID_CREDENTIALS");
    }

    /** ID-04. Time is not measured: exactly one calculation each, and PasswordHasherTests shows what it calculates. */
    @Test
    void unknownAddressAndWrongPasswordLookTheSame() {
        var unknown = browser.login("nobody@example.test", PASSWORD, "X-Request-ID", "same-request");
        var wrong = browser.login(EMAIL, "another-violet-kettle", "X-Request-ID", "same-request");

        assertRefused(unknown, 401, "INVALID_CREDENTIALS");
        assertThat(unknown.body()).isEqualTo(wrong.body());
        assertThat(names(unknown.headers())).isEqualTo(names(wrong.headers()));
        verify(passwords, times(2)).matches(anyString(), any());
        verify(passwords).matches(PASSWORD, null);
        assertThat(sessions()).isZero();
        assertThat(browser.session()).isNull();
    }

    static Stream<String> damagedHashes() {
        var hash = hash(PASSWORD);
        return Stream.of(
                "{bcrypt}" + PASSWORD,
                "{unknown}" + PASSWORD,
                hash.replace("$2a$04$", "$2a$31$"),
                hash.replace("$2a$04$", "$2a$03$"),
                hash.substring(0, hash.length() - 1));
    }

    @ParameterizedTest
    @MethodSource
    void damagedHashes(String stored, CapturedOutput output) {
        changePassword(stored);

        assertRefused(browser.login(EMAIL, PASSWORD), 401, "INVALID_CREDENTIALS");

        verify(passwords).matches(PASSWORD, stored);
        assertThat(output)
                .contains("Login failed: the stored password hash is damaged")
                .doesNotContain(stored, PASSWORD);
    }

    /** ID-06 and D8: whoever does not know the password learns nothing about the lock. */
    @Test
    void lockIsShownOnlyAfterTheCorrectPassword() {
        setStatus("LOCKED");

        assertRefused(browser.login(EMAIL, "another-violet-kettle"), 401, "INVALID_CREDENTIALS");
        assertRefused(browser.login(EMAIL, PASSWORD), 403, "ACCOUNT_LOCKED");

        assertThat(sessions()).isZero();
        assertThat(browser.session()).isNull();
        // Only the wrong password is counted.
        assertThat(attempts()).containsExactly("LOGIN_ACCOUNT 1", "LOGIN_ADDRESS 1");
    }

    // The account changes at a chosen moment

    @Test
    void passwordChangeDuringTheCalculationRefusesTheLogin() {
        afterTheCalculation(() -> changePassword(hash("another-violet-kettle")));

        assertRefused(browser.login(EMAIL, PASSWORD), 401, "INVALID_CREDENTIALS");

        assertThat(sessions()).isZero();
        assertThat(attempts()).containsExactly("LOGIN_ACCOUNT 1", "LOGIN_ACCOUNT_AND_ADDRESS 1", "LOGIN_ADDRESS 1");
    }

    @Test
    void lockDuringTheCalculationRefusesTheLogin() {
        afterTheCalculation(() -> {
            setStatus("LOCKED");
            changePassword(HASH);
        });
        assertRefused(browser.login(EMAIL, PASSWORD), 401, "INVALID_CREDENTIALS");

        // Also if somebody forgets to raise the version.
        setStatus("ACTIVE");
        afterTheCalculation(() -> setStatus("LOCKED"));
        assertRefused(browser.login(EMAIL, PASSWORD), 403, "ACCOUNT_LOCKED");
        assertThat(sessions()).isZero();
    }

    /**
     * The change commits after the last check and before the session is stored: a trigger raises the version when the login gives
     * its attempt back. The session gets the version of the checked password, so it is useless from the start.
     */
    @Test
    void changeAfterTheLastCheckMakesTheNewSessionUseless() {
        owner.execute("""
                CREATE FUNCTION reset_now() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER AS $$
                BEGIN UPDATE cun.user_account SET security_version = security_version + 1; RETURN OLD; END $$""");
        owner.execute("CREATE TRIGGER reset_now AFTER DELETE ON auth_throttle"
                + " FOR EACH ROW WHEN (OLD.scope = 'LOGIN_ACCOUNT_AND_ADDRESS') EXECUTE FUNCTION reset_now()");
        try {
            assertLoggedIn(browser.login(EMAIL, PASSWORD));
        } finally {
            owner.execute("DROP FUNCTION reset_now() CASCADE");
        }

        assertThat(sql.queryForObject("SELECT security_version FROM user_account", Integer.class))
                .isEqualTo(1);
        assertThat(sessionValue("securityVersion")).isEqualTo(0);
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertThat(sessions()).isZero();
    }

    /** Two browsers with the right password against a change of it, in no fixed order. Whatever wins, no old session survives. */
    @Test
    void parallelLoginsNeverSurviveAPasswordChange() throws Exception {
        for (int round = 0; round < 10; round++) {
            var browsers = List.of(new Browser(port), new Browser(port), new Browser(port));
            browsers.forEach(Browser::me);
            changePassword(HASH);
            parallel(4, number -> {
                if (number == 3) {
                    changePassword(hash("another-violet-kettle"));
                    return 0;
                }
                return browsers.get(number).login(EMAIL, PASSWORD).status();
            });

            assertThat(browsers).allSatisfy(each -> assertRefused(each.me(), 401, "UNAUTHENTICATED"));
            owner.execute("TRUNCATE auth_throttle");
        }
    }

    // Resources and failures

    @Test
    void noConnectionIsHeldDuringTheCalculation() {
        var free = new AtomicBoolean();
        afterTheCalculation(() -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            // A job can use one for a moment. One that belongs to this login would stay in use.
            var end = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            while (!free.get() && System.nanoTime() < end) {
                free.set(pool.getHikariPoolMXBean().getActiveConnections() == 0);
            }
        });

        assertLoggedIn(browser.login(EMAIL, PASSWORD));
        assertThat(free).isTrue();
    }

    /** ID-27: many addresses, many accounts, so that no counter of the database stops them. */
    @Test
    void manyLoginsAtOnceKeepNoMoreProcessorsBusyThanThereAre() throws Exception {
        var running = new AtomicInteger();
        var most = new AtomicInteger();
        var calculations = new AtomicInteger();
        var real = ReflectionTestUtils.getField(passwords, "encoder");
        ReflectionTestUtils.setField(passwords, "encoder", new PasswordEncoder() {
            @Override
            public String encode(CharSequence password) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean matches(CharSequence password, String hash) {
                most.accumulateAndGet(running.incrementAndGet(), Math::max);
                calculations.incrementAndGet();
                LockSupport.parkNanos(Duration.ofMillis(50).toNanos());
                running.decrementAndGet();
                return false;
            }
        });
        try {
            parallel(50, number -> {
                assertThatThrownBy(() ->
                                logins.login("nobody" + number + "@example.test", PASSWORD, "203.0.113." + number))
                        .isInstanceOf(InvalidCredentialsException.class);
                return null;
            });
        } finally {
            ReflectionTestUtils.setField(passwords, "encoder", real);
        }

        assertThat(calculations).hasValue(50);
        assertThat(most.get()).isBetween(1, Runtime.getRuntime().availableProcessors());
    }

    @ParameterizedTest
    @ValueSource(strings = {"user_account", "auth_throttle", "spring_session"})
    void withoutOneOfItsTablesNobodyLogsIn(String table) {
        browser.me();
        owner.execute("ALTER TABLE " + table + " RENAME TO gone");
        try {
            var answer = browser.login(EMAIL, PASSWORD);

            assertRefused(answer, 500, "INTERNAL_ERROR");
            assertThat(answer.body()).doesNotContain(table, "gone");
            assertThat(browser.session()).isNull();
        } finally {
            owner.execute("ALTER TABLE gone RENAME TO " + table);
        }
        assertLoggedIn(browser.login(EMAIL, PASSWORD));
    }

    @Test
    void logNamesTheAccountOnlyByItsId(CapturedOutput output) {
        browser.login(EMAIL, "another-violet-kettle");
        browser.login("nobody@example.test", PASSWORD);
        browser.login(EMAIL, PASSWORD);

        assertThat(output)
                .contains("Login failed: wrong password", "Login failed: unknown address", "Login succeeded")
                .doesNotContain(EMAIL, "nobody@", PASSWORD, "another-violet-kettle", HASH, browser.session());
    }

    private void afterTheCalculation(Runnable change) {
        clearInvocations(passwords);
        doAnswer(call -> {
                    var result = call.callRealMethod();
                    change.run();
                    return result;
                })
                .doCallRealMethod()
                .when(passwords)
                .matches(anyString(), any());
    }

    private static HashMap<String, Integer> names(HttpHeaders headers) {
        var names = new HashMap<String, Integer>();
        headers.forEach((name, values) -> names.put(name.toLowerCase(), values.size()));
        return names;
    }
}
