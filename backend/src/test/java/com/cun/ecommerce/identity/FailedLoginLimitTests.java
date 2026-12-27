package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.cun.ecommerce.CunApplication;
import com.cun.ecommerce.identity.internal.application.InvalidCredentialsException;
import com.cun.ecommerce.identity.internal.application.LoginService;
import com.cun.ecommerce.identity.internal.application.RateLimitedException;
import com.cun.ecommerce.identity.internal.persistence.AttemptCounter.Reservation;
import com.cun.fixture.Browser;
import com.cun.fixture.TestDatabase;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.http.HttpHeaders;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/** RL-1, RL-2 and RL-3b (ID-08). Several addresses are simulated by calling the service, which gets them from the controller. */
@Tag("database")
class FailedLoginLimitTests extends LoginTestBase {

    private static final String WRONG = "another-violet-kettle";
    private static final String HOME = "203.0.113.7";
    private static final Duration HOUR = Duration.ofHours(1);
    private static final byte[] KEY = new byte[32];

    @Autowired
    ScheduledTaskHolder schedule;

    @Test
    void sixthFailureInARowIsRefusedBeforeTheCalculation() {
        for (int i = 0; i < 5; i++) {
            assertRefused(browser.login(EMAIL, WRONG), 401, "INVALID_CREDENTIALS");
        }
        var windows = windows();

        for (var email : List.of(EMAIL, " AN@example.TEST")) {
            // Also with the correct password: otherwise the limit would only slow down who guesses wrong.
            var answer = browser.login(email, PASSWORD);

            assertRefused(answer, 429, "RATE_LIMITED");
            assertThat(answer.headers().getContentType()).hasToString("application/problem+json");
            assertThat(answer.json()).containsEntry("detail", "Too many attempts. Try again later.");
            assertThat(Integer.parseInt(answer.headers().getFirst(HttpHeaders.RETRY_AFTER)))
                    .isBetween(800, 900);
        }
        verify(passwords, times(5)).matches(anyString(), any());
        // RL-2 is not raised, and no window is longer.
        assertThat(attempts()).containsExactly("LOGIN_ACCOUNT 5", "LOGIN_ACCOUNT_AND_ADDRESS 5", "LOGIN_ADDRESS 7");
        assertThat(windows()).isEqualTo(windows);
        // The owner at another address is not disturbed.
        assertSuccess("198.51.100.1");
    }

    @Test
    void unknownAddressHasTheSameLimit() {
        for (int i = 0; i < 5; i++) {
            assertRefused(browser.login("nobody@example.test", WRONG), 401, "INVALID_CREDENTIALS");
        }
        assertRefused(browser.login("nobody@example.test", WRONG), 429, "RATE_LIMITED");
    }

    @Test
    void accountHasALimitForAllAddressesTogether() {
        for (int i = 0; i < 20; i++) {
            assertFailure(EMAIL, "203.0.113." + i / 5);
        }

        assertLimited(EMAIL, "198.51.100.1", 3_500, 3_600);
        assertFailure("other@example.test", "198.51.100.1");
    }

    /** One password tried at many accounts. */
    @Test
    void addressHasALimitForAllAccountsTogether() {
        assertFailure(EMAIL, "2001:db8:1:2::1");
        fill("LOGIN_ADDRESS", 99);
        assertFailure(EMAIL, "2001:db8:1:2:ffff::1");

        assertLimited("other@example.test", "2001:db8:1:2::3", 3_500, 3_600);
        // Stopped at the first counter: the others do not know this account.
        assertThat(attempts()).containsExactly("LOGIN_ACCOUNT 2", "LOGIN_ACCOUNT_AND_ADDRESS 2", "LOGIN_ADDRESS 100");
        assertSuccess("2001:db8:1:3::1");
    }

    @Test
    void correctPasswordIsNoFailure() {
        for (int i = 0; i < 4; i++) {
            assertFailure(EMAIL, HOME);
        }
        assertFailure(EMAIL, "198.51.100.1");

        assertSuccess(HOME);

        // This pair starts again. The account and the address keep their failures, and nothing for the success.
        assertThat(attempts())
                .containsExactly(
                        "LOGIN_ACCOUNT 5", "LOGIN_ACCOUNT_AND_ADDRESS 1", "LOGIN_ADDRESS 1", "LOGIN_ADDRESS 4");
        for (int i = 0; i < 30; i++) {
            assertSuccess("198.51.100.2");
        }
        assertThat(attempts()).hasSize(4);
    }

    @Test
    void fiftyGuessesAtOnceAreFiveGuesses() throws Exception {
        var outcomes = parallel(50, number -> outcome(number % 2 == 0 ? EMAIL : "nobody@example.test", HOME));

        assertThat(outcomes).filteredOn("wrong"::equals).hasSize(10);
        assertThat(outcomes).filteredOn("limited"::equals).hasSize(40);
        assertThat(attempts())
                .containsExactly(
                        "LOGIN_ACCOUNT 5",
                        "LOGIN_ACCOUNT 5",
                        "LOGIN_ACCOUNT_AND_ADDRESS 5",
                        "LOGIN_ACCOUNT_AND_ADDRESS 5",
                        "LOGIN_ADDRESS 50");
    }

    @Test
    void attemptsAreCountedWhileTheCalculationRunsAndAfterACrash() {
        doAnswer(call -> {
                    assertThat(attempts())
                            .containsExactly("LOGIN_ACCOUNT 1", "LOGIN_ACCOUNT_AND_ADDRESS 1", "LOGIN_ADDRESS 1");
                    throw new IllegalStateException("crash");
                })
                .doCallRealMethod()
                .when(passwords)
                .matches(anyString(), any());

        assertRefused(browser.login(EMAIL, PASSWORD), 500, "INTERNAL_ERROR");

        assertThat(attempts()).containsExactly("LOGIN_ACCOUNT 1", "LOGIN_ACCOUNT_AND_ADDRESS 1", "LOGIN_ADDRESS 1");
    }

    // Windows

    @Test
    void newWindowStartsAfterTheEndOfTheOld() {
        for (int i = 0; i < 5; i++) {
            assertFailure(EMAIL, HOME);
        }
        age("14 minutes 55 seconds");
        assertLimited(EMAIL, HOME, 1, 5);

        age("5 seconds");
        assertFailure(EMAIL, HOME);
        assertThat(attempts()).containsExactly("LOGIN_ACCOUNT 6", "LOGIN_ACCOUNT_AND_ADDRESS 1", "LOGIN_ADDRESS 7");
    }

    /** The windows end during a login, and others fail in the new ones. The late success must not give back their attempts. */
    @Test
    void lateSuccessDoesNotChangeTheNextWindow() {
        doAnswer(call -> {
                    var result = call.callRealMethod();
                    age("61 minutes");
                    assertFailure(EMAIL, HOME);
                    assertFailure(EMAIL, HOME);
                    return result;
                })
                .doCallRealMethod()
                .when(passwords)
                .matches(anyString(), any());

        assertSuccess(HOME);

        assertThat(attempts()).containsExactly("LOGIN_ACCOUNT 2", "LOGIN_ACCOUNT_AND_ADDRESS 2", "LOGIN_ADDRESS 2");
    }

    /** The same for the counter alone, with the exact start of the old window. */
    @Test
    void attemptBelongsToItsWindow() {
        counter.reserve("TEST", KEY, 5, HOUR);
        age("61 minutes");
        var old = new Reservation(
                "TEST", KEY, sql.queryForObject("SELECT window_start FROM auth_throttle", OffsetDateTime.class));
        var present = counter.reserve("TEST", KEY, 5, HOUR).orElseThrow();

        counter.giveBack(old);
        counter.forget(old);
        assertThat(attempts()).containsExactly("TEST 1");

        counter.reserve("TEST", KEY, 5, HOUR);
        counter.giveBack(present);
        assertThat(attempts()).containsExactly("TEST 1");
        counter.giveBack(present);
        assertThat(attempts()).isEmpty();
        // Never below zero, and no error.
        assertThatCode(() -> counter.giveBack(present)).doesNotThrowAnyException();
        assertThat(attempts()).isEmpty();
    }

    /** Parallel successes and failures in one window: exactly the failures remain. Few attempts, so the row often disappears. */
    @Test
    void parallelAttemptsAreGivenBackExactly() throws Exception {
        parallel(8, number -> {
            for (int i = 0; i < 100; i++) {
                counter.giveBack(counter.reserve("TEST", KEY, 1_000, HOUR).orElseThrow());
            }
            return null;
        });
        assertThat(attempts()).isEmpty();

        parallel(8, number -> {
            for (int i = 0; i < 50; i++) {
                var attempt = counter.reserve("TEST", KEY, 1_000, HOUR).orElseThrow();
                // Two threads fail each time.
                if (number > 1) {
                    counter.giveBack(attempt);
                }
            }
            return null;
        });
        var remaining = sql.queryForObject("SELECT coalesce(sum(attempts), 0) FROM auth_throttle", Integer.class);
        assertThat(remaining).isEqualTo(100);
    }

    @Test
    void parallelReservationsCannotPassTheLimit() throws Exception {
        var granted =
                parallel(40, number -> counter.reserve("TEST", KEY, 5, HOUR).isPresent());

        assertThat(granted).filteredOn(Boolean::booleanValue).hasSize(5);
        assertThat(attempts()).containsExactly("TEST 5");
    }

    @Test
    void jobDeletesEndedWindowsOfEachLimit() {
        assertFailure(EMAIL, HOME);
        age("16 minutes");
        runJob();
        assertThat(attempts()).containsExactly("LOGIN_ACCOUNT 1", "LOGIN_ADDRESS 1");

        age("45 minutes");
        runJob();
        assertThat(attempts()).isEmpty();
    }

    /** Another start of the application, as in the containers: it finds the counts, and takes the address from nginx. */
    @Test
    void countsSurviveARestart() {
        for (int i = 0; i < 5; i++) {
            assertFailure(EMAIL, HOME);
        }
        // Without a proxy the header is only a claim of the client.
        assertLoggedIn(browser.login(EMAIL, PASSWORD, "X-Forwarded-For", HOME));
        var settings = Stream.concat(
                        TestDatabase.settings().entrySet().stream().map(it -> "--" + it.getKey() + "=" + it.getValue()),
                        Stream.of("--server.port=0", "--server.forward-headers-strategy=native"))
                .toArray(String[]::new);

        try (var second = new SpringApplicationBuilder(CunApplication.class).run(settings)) {
            var other = new Browser(second.getEnvironment().getProperty("local.server.port", Integer.class));

            assertThat(other.login(EMAIL, PASSWORD, "X-Forwarded-For", HOME).status())
                    .isEqualTo(429);
            assertLoggedIn(other.login(EMAIL, PASSWORD, "X-Forwarded-For", "198.51.100.1"));
        }
    }

    @Test
    void refusedLoginDoesNotAskForTheAccount() {
        fill("LOGIN_ADDRESS", 100, HOME);
        clearInvocations(passwords);

        assertThat(outcome(EMAIL, HOME)).isEqualTo("limited");

        verify(passwords, never()).matches(anyString(), any());
    }

    private void fill(String scope, int attempts) {
        assertThat(owner.update("UPDATE auth_throttle SET attempts = ? WHERE scope = ?", attempts, scope))
                .isEqualTo(1);
    }

    private void fill(String scope, int attempts, String address) {
        assertFailure("other@example.test", address);
        fill(scope, attempts);
    }

    private void age(String time) {
        owner.update("UPDATE auth_throttle SET window_start = window_start - ?::interval", time);
    }

    private List<OffsetDateTime> windows() {
        return sql.queryForList("SELECT window_start FROM auth_throttle ORDER BY scope", OffsetDateTime.class);
    }

    private void runJob() {
        assertThat(schedule.getScheduledTasks())
                .filteredOn(task -> task.toString().contains("LoginLimit"))
                .singleElement()
                .satisfies(task -> task.getTask().getRunnable().run());
    }

    private String outcome(String email, String address) {
        try {
            logins.login(email, WRONG, address);
            return "success";
        } catch (InvalidCredentialsException wrong) {
            return "wrong";
        } catch (RateLimitedException limited) {
            return "limited";
        }
    }

    private void assertFailure(String email, String address) {
        assertThat(outcome(email, address)).isEqualTo("wrong");
    }

    private void assertSuccess(String address) {
        assertThat(logins.login(EMAIL, PASSWORD, address))
                .extracting(LoginService.Login::securityVersion)
                .isEqualTo(0);
    }

    private void assertLimited(String email, String address, int least, int most) {
        assertThatThrownBy(() -> logins.login(email, PASSWORD, address))
                .isInstanceOfSatisfying(
                        RateLimitedException.class,
                        error -> assertThat(error.retryAfter().toSeconds()).isBetween((long) least, (long) most));
    }
}
