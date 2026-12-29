package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.TestDatabase;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Password change of somebody who is logged in: RL-7 (ID-08), sessions (ID-05, ID-15, ID-22, ID-28) and other changes at the same
 * time (ID-13, ID-25, ID-29).
 */
@ExtendWith(OutputCaptureExtension.class)
@Tag("database")
class PasswordChangeTests extends PasswordResetTestBase {

    private static final String PATH = "/api/v1/me/password";
    private static final String WRONG = "another-violet-kettle";
    private static final String COUNTER = "PASSWORD_CHANGE_ACCOUNT ";
    private static final String CHANGED = "ACCOUNT true PASSWORD_CHANGED {}";

    @Autowired
    DataSource connections;

    @Autowired
    ScheduledTaskHolder schedule;

    @BeforeEach
    void logIn() {
        browser.login(EMAIL, PASSWORD);
        browser.me();
        clearInvocations(passwords);
    }

    // Success

    @Test
    void changeEndsEverySessionAndLinkAndGivesThisBrowserANewOne() {
        var other = new Browser(port);
        other.login(EMAIL, PASSWORD);
        var links = List.of(newToken(account), newToken(account));
        var old = copy();

        var answer = change(PASSWORD, NEW_PASSWORD);

        assertThat(answer.status()).isEqualTo(204);
        assertThat(answer.body()).isNull();
        assertThat(cookiesOf(answer)).hasSize(2);
        assertThat(cookiesOf(answer)).contains("__Host-CUN_SESSION=ID; Path=/; Secure; HttpOnly; SameSite=Lax");
        assertThat(cookiesOf(answer)).anyMatch(it -> it.startsWith("XSRF-TOKEN=; Expires=Thu, 01 Jan 1970"));
        assertThat(version()).isEqualTo(1);
        assertThat(storedHash()).startsWith("{bcrypt}$2a$12$");
        assertThat(entries()).containsExactly(CHANGED);
        assertDifferent(browser.session(), old.session());

        // This browser: the old token is useless, the next GET gives the new one.
        assertRefused(
                browser.send(HttpMethod.PATCH, "/api/v1/me", "{\"displayName\":\"X\"}"), 403, "CSRF_TOKEN_INVALID");
        assertLoggedIn(browser.me());
        assertDifferent(browser.token(), old.token());
        var mixed = copy();
        mixed.cookies.put("XSRF-TOKEN", old.token());
        assertRefused(rename(mixed), 403, "CSRF_TOKEN_INVALID");
        assertThat(rename(browser).status()).isEqualTo(200);

        // Everything else has ended. The late answer for the old session takes nothing away from the browser.
        assertRefused(other.me(), 401, "UNAUTHENTICATED");
        var late = old.me();
        assertRefused(late, 401, "UNAUTHENTICATED");
        assertThat(cookiesOf(late)).isEmpty();
        assertRefused(rename(old), 401, "UNAUTHENTICATED");
        assertThat(openLinks()).isZero();
        links.forEach(link -> assertRefused(reset(link, "eleven-orange-ladders"), 400, "RESET_LINK_INVALID"));
        assertRefused(new Browser(port).login(EMAIL, PASSWORD), 401, "INVALID_CREDENTIALS");
        assertLoggedIn(new Browser(port).login(EMAIL, NEW_PASSWORD));
    }

    /** Otherwise somebody could stay logged in for ever. */
    @Test
    void newSessionEndsWhenTheOldOneWouldHaveEnded() {
        var almost = Instant.now().minus(Duration.ofHours(12)).plusSeconds(60).toEpochMilli();
        setSessionValue("loginTime", almost);

        assertThat(change(PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);

        assertThat(sql.queryForList("SELECT attribute_name FROM spring_session_attributes ORDER BY 1", String.class))
                .containsExactly("accountId", "csrfToken", "loginTime", "securityVersion");
        assertThat(sessionValue("loginTime")).isEqualTo(almost);
        assertThat(sessionValue("securityVersion")).isEqualTo(1);
        assertLoggedIn(browser.me());
        setSessionValue("loginTime", almost - 60_000);
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
    }

    /** The current one only has to be correct. */
    @Test
    void oldShortPasswordCanBeChanged() {
        sql.update("UPDATE user_account SET password_hash = ?", hash("ngắn"));

        // The same letter, typed as two characters.
        assertThat(change("nga\u0306\u0301n", "mật-khẩu-rất-dài-e\u0302\u0301").status())
                .isEqualTo(204);
        assertLoggedIn(new Browser(port).login(EMAIL, "mật-khẩu-rất-dài-\u1EBF"));
    }

    @Test
    void calculationsHoldNoConnection() throws Exception {
        var pool = connections.unwrap(HikariDataSource.class).getHikariPoolMXBean();
        var active = new ArrayList<Integer>();
        doAnswer(call -> {
                    active.add(pool.getActiveConnections());
                    return call.callRealMethod();
                })
                .when(passwords)
                .hash(anyString());
        doAnswer(call -> {
                    active.add(pool.getActiveConnections());
                    return call.callRealMethod();
                })
                .when(passwords)
                .matches(anyString(), any());

        assertThat(change(PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);
        assertThat(active).containsExactly(0, 0);
    }

    // Refused

    @Test
    void wrongCurrentPasswordChangesNothing(CapturedOutput output) {
        var link = newToken(account);
        var before = state();

        assertRefused(change(WRONG, NEW_PASSWORD), 400, "CURRENT_PASSWORD_WRONG");

        assertThat(state()).isEqualTo(before);
        assertThat(attempts()).containsExactly(COUNTER + 1);
        assertThat(output).contains("Password not changed: wrong current password");
        assertLoggedIn(browser.me());
        assertThat(reset(link, NEW_PASSWORD).status()).isEqualTo(204);
    }

    /** None of them costs a calculation or an attempt. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "currentPassword|is required|{\"newPassword\":\"" + NEW_PASSWORD + "\"}",
                "currentPassword|is required|{\"currentPassword\":\"\",\"newPassword\":\"" + NEW_PASSWORD + "\"}",
                "currentPassword|contains invalid characters|{\"currentPassword\":\"a\\ud800\",\"newPassword\":\""
                        + NEW_PASSWORD + "\"}",
                "newPassword|is required|{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":null}",
                "newPassword|must have at least 15 characters|{\"currentPassword\":\"" + PASSWORD
                        + "\",\"newPassword\":\"fourteen-chars\"}",
                "newPassword|contains invalid characters|{\"currentPassword\":\"" + PASSWORD
                        + "\",\"newPassword\":\"violet-kettle-on\\udc00\"}",
                "newPassword|is too easy to guess|{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + EMAIL
                        + "\"}",
                "newPassword|is too easy to guess|{\"currentPassword\":\"" + PASSWORD
                        + "\",\"newPassword\":\"abcabcabcabcabcabc\"}"
            })
    void unacceptableValuesAreRefusedFirst(String field, String message, String body) {
        var before = state();

        var answer = browser.send(HttpMethod.PUT, PATH, body);

        assertRefused(answer, 400, "VALIDATION_FAILED");
        assertThat(answer.json()).containsEntry("errors", List.of(Map.of("field", field, "message", message)));
        assertNothingHappened(before);
    }

    @Test
    void moreThan72BytesNeverReachTheCalculation() {
        var before = state();
        // 24 letters with 3 bytes each fit.
        var longest = "ế".repeat(23) + "ab";

        for (var body : List.of(
                Map.of("currentPassword", longest + "cd", "newPassword", NEW_PASSWORD),
                Map.of("currentPassword", PASSWORD, "newPassword", longest + "cd"))) {
            var answer = send(browser, HttpMethod.PUT, PATH, body);
            assertRefused(answer, 400, "VALIDATION_FAILED");
            assertThat(answer.body()).contains("is too long");
        }
        for (var body : List.of("{\"currentPassword\":1,\"newPassword\":2}", "[]", "{")) {
            assertRefused(browser.send(HttpMethod.PUT, PATH, body), 400, "MALFORMED_REQUEST");
        }
        assertNothingHappened(before);
        assertThat(change(PASSWORD, longest).status()).isEqualTo(204);
    }

    private void assertNothingHappened(List<Object> before) {
        assertThat(state()).isEqualTo(before);
        assertThat(attempts()).isEmpty();
        verify(passwords, never()).matches(anyString(), any());
        verify(passwords, never()).hash(anyString());
        assertLoggedIn(browser.me());
    }

    /** RL-9. Nothing is calculated, and the attempt stays counted, as at the login. */
    @Test
    void busyServerChangesNothing() {
        var before = state();
        var free = (Semaphore) ReflectionTestUtils.getField(passwords, "calculations");
        int permits = free.drainPermits();
        ReflectionTestUtils.setField(passwords, "maxWait", Duration.ZERO);
        try {
            var answer = change(PASSWORD, NEW_PASSWORD);

            assertRefused(answer, 429, "RATE_LIMITED");
            assertThat(answer.headers().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("5");
        } finally {
            free.release(permits);
            ReflectionTestUtils.setField(passwords, "maxWait", Duration.ofSeconds(60));
        }
        assertThat(state()).isEqualTo(before);
        assertThat(attempts()).containsExactly(COUNTER + 1);
        assertThat(change(PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);
    }

    // RL-7

    @Test
    void sixthWrongPasswordIsRefusedBeforeTheCalculation() {
        for (int i = 0; i < 4; i++) {
            assertRefused(change(WRONG, NEW_PASSWORD), 400, "CURRENT_PASSWORD_WRONG");
        }
        // A correct one is no failure and gives back only itself.
        assertThat(change(PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);
        assertThat(attempts()).containsExactly(COUNTER + 4);
        assertRefused(change(WRONG, PASSWORD), 400, "CURRENT_PASSWORD_WRONG");
        clearInvocations(passwords);

        // In every session of the account, and also with the correct password.
        var other = new Browser(port);
        other.login(EMAIL, NEW_PASSWORD);
        clearInvocations(passwords);
        for (var session : List.of(browser, other)) {
            var answer = change(session, NEW_PASSWORD, PASSWORD);
            assertRefused(answer, 429, "RATE_LIMITED");
            assertThat(Integer.parseInt(answer.headers().getFirst(HttpHeaders.RETRY_AFTER)))
                    .isBetween(800, 900);
        }
        verify(passwords, never()).matches(anyString(), any());
        assertThat(version()).isEqualTo(1);
        // The login has its own counters.
        assertLoggedIn(new Browser(port).login(EMAIL, NEW_PASSWORD));

        age("14 minutes 50 seconds");
        assertRefused(change(NEW_PASSWORD, PASSWORD), 429, "RATE_LIMITED");
        age("10 seconds");
        assertThat(change(NEW_PASSWORD, PASSWORD).status()).isEqualTo(204);
        assertThat(attempts()).isEmpty();
    }

    @Test
    void fiftyGuessesAtOnceAreFiveGuesses() throws Exception {
        var answers = parallel(50, number -> change(copy(), WRONG, NEW_PASSWORD));

        assertThat(answers)
                .extracting(Answer::status)
                .filteredOn(it -> it == 400)
                .hasSize(5);
        assertThat(answers)
                .extracting(Answer::status)
                .filteredOn(it -> it == 429)
                .hasSize(45);
        verify(passwords, times(5)).matches(anyString(), any());
        assertThat(attempts()).containsExactly(COUNTER + 5);
    }

    /** The window ends during the calculation, and others fail in the new one. */
    @Test
    void lateSuccessDoesNotChangeTheNextWindow() {
        doAnswer(call -> {
                    age("16 minutes");
                    assertRefused(change(copy(), WRONG, NEW_PASSWORD), 400, "CURRENT_PASSWORD_WRONG");
                    assertRefused(change(copy(), WRONG, NEW_PASSWORD), 400, "CURRENT_PASSWORD_WRONG");
                    return call.callRealMethod();
                })
                .doCallRealMethod()
                .when(passwords)
                .matches(anyString(), any());

        assertThat(change(PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);
        assertThat(attempts()).containsExactly(COUNTER + 2);
    }

    @Test
    void countSurvivesARestart() {
        for (int i = 0; i < 5; i++) {
            change(WRONG, NEW_PASSWORD);
        }
        var settings = Stream.concat(
                        TestDatabase.settings().entrySet().stream().map(it -> "--" + it.getKey() + "=" + it.getValue()),
                        Stream.of("--server.port=0"))
                .toArray(String[]::new);

        try (var second = new SpringApplicationBuilder(CunApplication.class).run(settings)) {
            var restarted = new Browser(second.getEnvironment().getProperty("local.server.port", Integer.class));
            restarted.cookies.putAll(browser.cookies);
            assertRefused(change(restarted, PASSWORD, NEW_PASSWORD), 429, "RATE_LIMITED");
        }
    }

    @Test
    void resetAndJobDeleteTheCounter() {
        change(WRONG, NEW_PASSWORD);
        assertThat(reset(newToken(account), NEW_PASSWORD).status()).isEqualTo(204);
        assertThat(attempts()).isEmpty();

        browser.login(EMAIL, NEW_PASSWORD);
        change(WRONG, PASSWORD);
        runJob();
        assertThat(attempts()).containsExactly(COUNTER + 1);
        age("16 minutes");
        runJob();
        assertThat(attempts()).isEmpty();
    }

    private void runJob() {
        assertThat(schedule.getScheduledTasks())
                .filteredOn(task -> task.toString().contains("PasswordChangeLimit"))
                .singleElement()
                .satisfies(task -> task.getTask().getRunnable().run());
    }

    // Undone

    /** ID-19, ID-22 */
    @Test
    void withoutItsAuditEntryNothingChanges() {
        var other = new Browser(port);
        other.login(EMAIL, PASSWORD);
        newToken(account);
        var before = state();
        var session = browser.session();
        owner.execute("ALTER TABLE audit_log ADD CONSTRAINT no_entry CHECK (false) NOT VALID");
        try {
            assertRefused(change(PASSWORD, NEW_PASSWORD), 500, "INTERNAL_ERROR");
        } finally {
            owner.execute("ALTER TABLE audit_log DROP CONSTRAINT no_entry");
        }

        assertThat(state()).isEqualTo(before);
        assertThat(browser.session().equals(session)).isTrue();
        assertLoggedIn(browser.me());
        assertLoggedIn(other.me());
        assertThat(change(PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);
        assertThat(entries()).containsExactly(CHANGED);
    }

    /** What the database does from the commit on. */
    enum Broken {
        NEW_SESSION(
                "ALTER TABLE spring_session ADD CONSTRAINT refused CHECK (false) NOT VALID",
                "ALTER TABLE spring_session DROP CONSTRAINT refused",
                0),
        ATTRIBUTES(
                "ALTER TABLE spring_session_attributes RENAME TO gone",
                "ALTER TABLE gone RENAME TO spring_session_attributes",
                0),
        END_OF_THE_OLD_SESSION(
                "ALTER TABLE spring_session RENAME TO gone", "ALTER TABLE gone RENAME TO spring_session", 1);

        final String before;
        final String after;
        final int rowsLeft;

        Broken(String before, String after, int rowsLeft) {
            this.before = before;
            this.after = after;
            this.rowsLeft = rowsLeft;
        }
    }

    /** The password is changed, and the answer says so. Only the login is gone. */
    @ParameterizedTest
    @EnumSource
    void failureOfTheNewSessionIsNoFailureOfTheChange(Broken broken, CapturedOutput output) {
        var old = copy();
        between(() -> owner.execute(broken.before));
        Answer answer;
        try {
            answer = change(PASSWORD, NEW_PASSWORD);
        } finally {
            owner.execute(broken.after);
        }

        assertThat(answer.status()).isEqualTo(204);
        assertThat(answer.body()).isNull();
        assertThat(browser.cookies.keySet()).isEmpty();
        assertThat(version()).isEqualTo(1);
        assertThat(entries()).containsExactly(CHANGED);
        assertThat(sessions()).isEqualTo(broken.rowsLeft);
        assertThat(output).contains("No new session after a password change").doesNotContain("Request failed");
        assertHidden(output, old.session(), old.token(), PASSWORD, NEW_PASSWORD);
        assertRefused(old.me(), 401, "UNAUTHENTICATED");
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertLoggedIn(browser.login(EMAIL, NEW_PASSWORD));
    }

    /** Spring Session ignores a violated constraint here, so it issues a session without content. That is no login. */
    @Test
    void newSessionWithoutItsValuesIsUseless() {
        between(() ->
                owner.execute("ALTER TABLE spring_session_attributes ADD CONSTRAINT refused CHECK (false) NOT VALID"));
        try {
            assertThat(change(PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);
        } finally {
            owner.execute("ALTER TABLE spring_session_attributes DROP CONSTRAINT refused");
        }

        assertThat(browser.session()).isNotNull();
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertLoggedIn(browser.login(EMAIL, NEW_PASSWORD));
    }

    @ParameterizedTest
    @ValueSource(strings = {"user_account", "spring_session"})
    void databaseErrorIsNeitherALoginNorAGuest(String table) {
        var before = state();
        owner.execute("ALTER TABLE " + table + " RENAME TO gone");
        try {
            assertRefused(change(PASSWORD, NEW_PASSWORD), 500, "INTERNAL_ERROR");
        } finally {
            owner.execute("ALTER TABLE gone RENAME TO " + table);
        }
        assertThat(state()).isEqualTo(before);
        assertLoggedIn(browser.me());
    }

    // Between the commit and the new session (ID-28)

    enum Event {
        NOTHING,
        LOCK,
        OTHER_VERSION,
        RESET
    }

    /** The new session has the version of its own change, so whatever comes after it ends it. */
    @ParameterizedTest
    @EnumSource
    void newSessionDoesNotSurviveALaterEvent(Event event) {
        between(() -> {
            switch (event) {
                case NOTHING -> {}
                case LOCK ->
                    sql.update("UPDATE user_account SET status = 'LOCKED', security_version = security_version + 1");
                case OTHER_VERSION -> sql.update("UPDATE user_account SET security_version = security_version + 1");
                case RESET ->
                    assertThat(reset(newToken(account), "eleven-orange-ladders").status())
                            .isEqualTo(204);
            }
        });

        assertThat(change(PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);

        assertThat(sessionValue("securityVersion")).isEqualTo(1);
        assertThat(browser.session()).isNotNull();
        if (event == Event.NOTHING) {
            assertLoggedIn(browser.me());
        } else {
            assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        }
    }

    /** Runs the action after the commit of the next change and before its new session. */
    private void between(Runnable action) {
        doAnswer(call -> {
                    var version = call.callRealMethod();
                    action.run();
                    return version;
                })
                .doCallRealMethod()
                .when(profile)
                .changePassword(any(), anyString(), anyString());
    }

    /** A request has read the old session, then the password changes, then the request ends and saves its session. */
    @Test
    void lateRequestDoesNotBringTheOldSessionBack() throws Exception {
        var old = copy();
        var running = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
                    var result = call.callRealMethod();
                    running.countDown();
                    assertThat(release.await(20, TimeUnit.SECONDS)).isTrue();
                    return result;
                })
                .doCallRealMethod()
                .when(logins)
                .accountOfSession(any(), anyInt());
        var late = CompletableFuture.supplyAsync(old::me);
        assertThat(running.await(20, TimeUnit.SECONDS)).isTrue();

        assertThat(change(PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);
        release.countDown();

        var answer = late.get(20, TimeUnit.SECONDS);
        assertThat(answer.status()).isEqualTo(200);
        assertThat(sessions()).isEqualTo(1);
        assertRefused(old.me(), 401, "UNAUTHENTICATED");
        assertLoggedIn(browser.me());
    }

    // At the same time

    /** Both have passed the check of the old password and wait for the account. */
    @Test
    void twoChangesAtOnceOneWins() {
        var other = new Browser(port);
        other.login(EMAIL, PASSWORD);
        other.me();

        var answers = whileLocked(
                List.of(() -> change(PASSWORD, NEW_PASSWORD), () -> change(other, PASSWORD, "eleven-orange-ladders")),
                () -> {});

        assertThat(answers.getFirst().status()).isEqualTo(204);
        assertRefused(answers.getLast(), 401, "UNAUTHENTICATED");
        assertThat(version()).isEqualTo(1);
        assertThat(entries()).containsExactly(CHANGED);
        assertLoggedIn(browser.me());
        assertRefused(other.me(), 401, "UNAUTHENTICATED");
        assertLoggedIn(new Browser(port).login(EMAIL, NEW_PASSWORD));
        // Its password was correct, so nothing is counted.
        assertThat(attempts()).isEmpty();
    }

    /** ID-25 with the real code for both. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void changeAndResetAtOnce(boolean changeFirst) {
        var link = newToken(account);
        var resetPassword = "eleven-orange-ladders";
        Supplier<Answer> change = () -> change(PASSWORD, NEW_PASSWORD);
        Supplier<Answer> reset = () -> reset(link, resetPassword);

        var answers = whileLocked(changeFirst ? List.of(change, reset) : List.of(reset, change), () -> {});

        assertThat(answers.getFirst().status()).isEqualTo(204);
        assertRefused(
                answers.getLast(), changeFirst ? 400 : 401, changeFirst ? "RESET_LINK_INVALID" : "UNAUTHENTICATED");
        assertThat(version()).isEqualTo(1);
        assertThat(entries()).hasSize(1);
        assertThat(openLinks()).isZero();
        assertThat(browser.me().status()).isEqualTo(changeFirst ? 200 : 401);
        assertLoggedIn(new Browser(port).login(EMAIL, changeFirst ? NEW_PASSWORD : resetPassword));
    }

    /** ID-29: revoked while the calculation or the wait for the lock was running. */
    @ParameterizedTest
    @ValueSource(strings = {"status = 'LOCKED'", "security_version = security_version + 1"})
    void revokedLoginCannotChangeThePassword(String revocation) {
        newToken(account);

        var answers = whileLocked(
                List.of(() -> change(PASSWORD, NEW_PASSWORD)),
                () -> sql.update("UPDATE user_account SET " + revocation));

        assertRefused(answers.getFirst(), 401, "UNAUTHENTICATED");
        assertThat(storedHash().equals(HASH)).isTrue();
        assertThat(entries()).isEmpty();
        assertThat(openLinks()).isEqualTo(1);
    }

    /** ID-13: whatever the order, nobody who knew only the old password is logged in afterwards. */
    @RepeatedTest(10)
    void loginWithTheOldPasswordAtTheSameTime() throws Exception {
        var old = new Browser(port);
        old.me();

        var results = parallel(2, number -> {
            if (number == 0) {
                return change(PASSWORD, NEW_PASSWORD);
            }
            // The change calculates for about a quarter of a second.
            Thread.sleep((long) (Math.random() * 400));
            return old.login(EMAIL, PASSWORD);
        });

        assertThat(results.getFirst().status()).isEqualTo(204);
        assertThat(results.getLast().status()).isIn(200, 401);
        assertRefused(old.me(), 401, "UNAUTHENTICATED");
        assertLoggedIn(browser.me());
    }

    // Helpers

    private Answer change(String current, String next) {
        return change(browser, current, next);
    }

    private static Answer change(Browser browser, String current, String next) {
        return send(browser, HttpMethod.PUT, PATH, Map.of("currentPassword", current, "newPassword", next));
    }

    private static Answer rename(Browser browser) {
        return browser.send(HttpMethod.PATCH, "/api/v1/me", "{\"displayName\":\"Bình\"}");
    }

    private Browser copy() {
        var copy = new Browser(port);
        copy.cookies.putAll(browser.cookies);
        return copy;
    }

    private void age(String time) {
        owner.update("UPDATE auth_throttle SET window_start = window_start - ?::interval", time);
    }
}
