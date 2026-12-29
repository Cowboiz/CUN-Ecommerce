package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.MailServer.Behaviour;
import com.zaxxer.hikari.HikariDataSource;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** From the forgotten password to the new one: ID-08, ID-11 to ID-14, ID-22 and ID-26. */
@Tag("database")
@ExtendWith(OutputCaptureExtension.class)
class PasswordResetTests extends PasswordResetTestBase {

    private static final String UNKNOWN = "nobody@example.test";

    @Autowired
    DataSource connections;

    @Autowired
    ScheduledTaskHolder schedule;

    /** ID-13 */
    @Test
    void linkFromTheEmailChangesThePasswordAndEndsAllSessions() throws Exception {
        var phone = new Browser(port);
        phone.login(EMAIL, PASSWORD);
        browser.login(EMAIL, PASSWORD);

        var token = tokenFromEmail(1);
        assertThat(MAIL.await(1).recipient()).isEqualTo(EMAIL);
        // Asking changes nothing: anybody can do it.
        assertLoggedIn(browser.me());
        assertThat(version()).isZero();

        // Also the browser that does it is logged out.
        var answer = reset(browser, token, NEW_PASSWORD);

        assertThat(answer.status()).isEqualTo(204);
        assertThat(answer.body()).isNull();
        assertThat(cookiesOf(answer)).noneMatch(cookie -> cookie.contains("SESSION"));
        // Still in the table. The new version is what ends them.
        assertThat(sessions()).isEqualTo(2);
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertRefused(phone.me(), 401, "UNAUTHENTICATED");
        assertThat(version()).isEqualTo(1);
        assertThat(storedHash()).startsWith("{bcrypt}$2a$12$");
        assertThat(sql.queryForObject("SELECT updated_at > created_at FROM user_account", Boolean.class))
                .isTrue();
        assertThat(entries()).containsExactly("ACCOUNT true PASSWORD_RESET {}");
        assertThat(sql.queryForObject("SELECT correlation_id IS NOT NULL FROM audit_log", Boolean.class))
                .isTrue();

        assertRefused(new Browser(port).login(EMAIL, PASSWORD), 401, "INVALID_CREDENTIALS");
        assertLoggedIn(new Browser(port).login(EMAIL, NEW_PASSWORD));
    }

    @Test
    void databaseHasOnlyTheHashAndTheRightEnd() throws Exception {
        var token = tokenFromEmail(1);

        var row = owner.queryForMap("""
                SELECT token_hash = sha256(?::bytea) AS hashed, expires_at - created_at = interval '30 minutes' AS half_an_hour,
                       used_at IS NULL AS open, user_id, t::text AS everything
                  FROM password_reset_token t""", token.getBytes());
        assertThat(row)
                .containsEntry("hashed", true)
                .containsEntry("half_an_hour", true)
                .containsEntry("open", true);
        assertThat(row).containsEntry("user_id", account);
        assertHidden(row.get("everything").toString(), token);
    }

    /** ID-11 */
    @Test
    void answerIsTheSameForEveryAddress(CapturedOutput output) throws Exception {
        var locked = account("locked@example.test", HASH);
        owner.update("UPDATE user_account SET status = 'LOCKED' WHERE id = ?", locked);

        var answers = new HashSet<Object>();
        for (var email : List.of(EMAIL, UNKNOWN, "locked@example.test")) {
            var answer = request(email);
            assertThat(answer.status()).isEqualTo(202);
            assertThat(answer.body()).isNull();
            var headers = new HttpHeaders(answer.headers());
            headers.remove("X-Request-ID");
            headers.remove(HttpHeaders.DATE);
            answers.add(headers.toString());
        }

        assertThat(answers).hasSize(1);
        await(
                "all are done",
                () -> output.getOut().contains("Reset link sent")
                        && output.getOut().contains("Reset link not sent: unknown address")
                        && output.getOut().contains("Reset link not sent: the account is locked"));
        assertThat(MAIL.emails()).hasSize(1);
        assertThat(sql.queryForList("SELECT user_id FROM password_reset_token", Object.class))
                .containsExactly(account);
        // No account counter for the other two either.
        assertThat(attempts()).containsExactly("RESET_ACCOUNT 1", "RESET_ADDRESS 3");
        assertHidden(output, EMAIL, UNKNOWN, "locked@example.test");
    }

    /** ID-11: while nobody can read the accounts, the request is answered. So its thread does not need them. */
    @Test
    void requestDoesNotWaitForTheAccount() throws Exception {
        var asOwner = new TransactionTemplate(
                new JdbcTransactionManager(flyway.getConfiguration().getDataSource()));
        asOwner.executeWithoutResult(status -> {
            owner.execute("LOCK TABLE user_account IN ACCESS EXCLUSIVE MODE");
            for (var email : List.of(EMAIL, UNKNOWN)) {
                var answer = CompletableFuture.supplyAsync(() -> request(email));
                assertThat(answer.orTimeout(10, TimeUnit.SECONDS).join().status())
                        .isEqualTo(202);
            }
            assertThat(MAIL.emails()).isEmpty();
        });

        MAIL.await(1);
    }

    /** ID-14 */
    @ParameterizedTest
    @EnumSource(names = "NORMAL", mode = EnumSource.Mode.EXCLUDE)
    void failingMailServerIsOnlyInTheLog(Behaviour behaviour, CapturedOutput output) throws Exception {
        MAIL.behave(behaviour);

        var requestId = "reset-request-" + behaviour.ordinal();

        var answer = request(EMAIL, "X-Request-ID", requestId);

        assertThat(answer.status()).isEqualTo(202);
        // The line leads to the request, and has the reason but not the address. Another line can still come from the
        // test before.
        Supplier<List<String>> lines = () -> output.getOut()
                .lines()
                .filter(line -> line.contains(requestId) && line.contains("Reset link"))
                .toList();
        await("the failure is logged", () -> !lines.get().isEmpty());
        assertThat(lines.get()).hasSize(1).allMatch(line -> line.endsWith("Reset link not sent"));
        assertThat(output.getOut()).contains("EmailNotSentException", "org.eclipse.angus.mail");
        assertHidden(output, EMAIL);

        // The user asks again.
        MAIL.behave(Behaviour.NORMAL);
        assertThat(reset(tokenFromEmail(1), NEW_PASSWORD).status()).isEqualTo(204);
    }

    enum Dead {
        USED,
        EXPIRED,
        REPLACED,
        CHANGED,
        LOCKED_ACCOUNT
    }

    /** ID-12: one answer for all, and no expensive calculation. */
    @ParameterizedTest
    @EnumSource
    void linkThatIsNotValidChangesNothing(Dead reason) throws Exception {
        var token = tokenFromEmail(1);
        switch (reason) {
            case USED -> owner.update("UPDATE password_reset_token SET used_at = now()");
            case EXPIRED ->
                owner.update(
                        "UPDATE password_reset_token SET created_at = now() - interval '30 minutes', expires_at = now()");
            case REPLACED -> assertDifferent(tokenFromEmail(2), token);
            case CHANGED -> token = (token.charAt(0) == 'A' ? "B" : "A") + token.substring(1);
            case LOCKED_ACCOUNT -> setStatus("LOCKED");
        }
        var before = state();

        var answer = reset(token, NEW_PASSWORD);

        assertRefused(answer, 400, "RESET_LINK_INVALID");
        assertThat(answer.json())
                .containsEntry("detail", "This link is not valid or no longer valid. Ask for a new one.")
                .doesNotContainKey("errors");
        assertHidden(answer.body(), token);
        assertThat(state()).isEqualTo(before);
        verify(passwords, never()).hash(anyString());
    }

    @Test
    void linkWorksUntilItsLastMoment() throws Exception {
        var token = tokenFromEmail(1);
        owner.update("UPDATE password_reset_token SET created_at = now() - interval '29 minutes',"
                + " expires_at = now() + interval '1 minute'");

        assertThat(reset(token, NEW_PASSWORD).status()).isEqualTo(204);
        assertRefused(reset(token, NEW_PASSWORD), 400, "RESET_LINK_INVALID");
    }

    /** There should be only one, but the reset does not rely on it. */
    @Test
    void resetEndsEveryOtherLinkOfTheAccount() {
        var other = newToken(account);

        assertThat(reset(newToken(account), NEW_PASSWORD).status()).isEqualTo(204);

        assertRefused(reset(other, NEW_PASSWORD), 400, "RESET_LINK_INVALID");
        assertThat(openLinks()).isZero();
    }

    @Test
    void linkBelongsToOneAccount() throws Exception {
        var other = account("other@example.test", HASH);
        var ofOther = newToken(other);

        assertThat(reset(tokenFromEmail(1), NEW_PASSWORD).status()).isEqualTo(204);

        // Neither the password nor the link of anybody else has changed.
        assertThat(sql.queryForObject("SELECT password_hash FROM user_account WHERE id = ?", String.class, other))
                .isEqualTo(HASH);
        assertThat(reset(ofOther, NEW_PASSWORD).status()).isEqualTo(204);
    }

    /** ID-12 */
    @Test
    void tenUsesAtOnceSucceedOnce() throws Exception {
        var token = tokenFromEmail(1);

        var answers = parallel(10, number -> reset(token, NEW_PASSWORD + number));

        assertThat(answers).extracting(Answer::status).containsOnlyOnce(204).containsOnly(204, 400);
        assertThat(version()).isEqualTo(1);
        assertThat(entries()).hasSize(1);
        var winner = answers.stream().map(Answer::status).toList().indexOf(204);
        assertLoggedIn(browser.login(EMAIL, NEW_PASSWORD + winner));
    }

    /** The rules of the registration. The link survives, so the user can try again. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "too-short",
                "PasswordPassword",
                "An-Long-Address@Example.test",
                "violet-kettle-on-a-boat-violet-kettle-on-a-boat-violet-kettle-on-a-boat-73"
            })
    void unacceptablePasswordKeepsTheLink(String password) throws Exception {
        owner.update("UPDATE user_account SET email = 'an-long-address@example.test'");
        var token = newToken(account);
        var before = state();

        var answer = reset(token, password);

        assertRefused(answer, 400, "VALIDATION_FAILED");
        assertThat(answer.json().get("errors")).asString().contains("newPassword");
        assertThat(state()).isEqualTo(before);
        verify(passwords, never()).hash(anyString());
        assertThat(reset(token, NEW_PASSWORD).status()).isEqualTo(204);
    }

    @Test
    void passwordIsStoredInItsNormalForm() {
        assertThat(reset(newToken(account), "mật-khẩu-rất-dài-e\u0302\u0301").status())
                .isEqualTo(204);

        assertLoggedIn(browser.login(EMAIL, "mật-khẩu-rất-dài-\u1EBF"));
    }

    @Test
    void calculationHoldsNoConnection() throws Exception {
        var token = newToken(account);
        var pool = connections.unwrap(HikariDataSource.class).getHikariPoolMXBean();
        var active = new AtomicInteger(-1);
        doAnswer(call -> {
                    active.set(pool.getActiveConnections());
                    return call.callRealMethod();
                })
                .when(passwords)
                .hash(anyString());

        assertThat(reset(token, NEW_PASSWORD).status()).isEqualTo(204);
        assertThat(active).hasValue(0);
    }

    /** ID-14, ID-19, ID-22: without its entry in the audit log, a reset does not happen. */
    @Test
    void failureInTheTransactionLeavesNothingHalfDone() throws Exception {
        browser.login(EMAIL, PASSWORD);
        var token = tokenFromEmail(1);
        var before = state();
        owner.execute("ALTER TABLE audit_log ADD CONSTRAINT no_entry CHECK (false) NOT VALID");
        try {
            assertRefused(reset(token, NEW_PASSWORD), 500, "INTERNAL_ERROR");
        } finally {
            owner.execute("ALTER TABLE audit_log DROP CONSTRAINT no_entry");
        }

        assertThat(state()).isEqualTo(before);
        assertLoggedIn(browser.me());
        assertThat(reset(token, NEW_PASSWORD).status()).isEqualTo(204);
    }

    /** ID-26 */
    @Test
    void sessionEndsAlsoWhenItCannotBeDeleted(CapturedOutput output) {
        browser.login(EMAIL, PASSWORD);
        browser.me();
        owner.execute("REVOKE DELETE ON spring_session FROM cun_app");
        try {
            assertThat(reset(newToken(account), NEW_PASSWORD).status()).isEqualTo(204);

            assertRefused(browser.me(), 401, "UNAUTHENTICATED");
            assertRefused(browser.me(), 401, "UNAUTHENTICATED");
            assertThat(sessions()).isEqualTo(1);
            assertThat(output).contains("An ended session was not deleted");
        } finally {
            owner.execute("GRANT DELETE ON spring_session TO cun_app");
        }
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertThat(sessions()).isZero();
    }

    /** Otherwise somebody who has just guessed wrongly could not log in with the new password. */
    @Test
    void resetForgetsTheFailedLoginsOfTheAccount() {
        for (int i = 0; i < 5; i++) {
            browser.login(EMAIL, "another-violet-kettle");
        }
        assertRefused(browser.login(EMAIL, PASSWORD), 429, "RATE_LIMITED");

        assertThat(reset(newToken(account), NEW_PASSWORD).status()).isEqualTo(204);

        assertThat(attempts()).noneMatch(counter -> counter.startsWith("LOGIN_ACCOUNT"));
        assertLoggedIn(browser.login(EMAIL, NEW_PASSWORD));
    }

    @Test
    void resetSucceedsAlsoWhenTheCountersCannotBeDeleted(CapturedOutput output) {
        owner.execute("REVOKE DELETE ON auth_throttle FROM cun_app");
        try {
            assertThat(reset(newToken(account), NEW_PASSWORD).status()).isEqualTo(204);
        } finally {
            owner.execute("GRANT DELETE ON auth_throttle TO cun_app");
        }
        assertThat(output).contains("The wrong passwords before a password reset were not deleted");
        assertThat(version()).isEqualTo(1);
    }

    /** RL-5b (ID-08): visible to the client, so it depends on the address of the client only. */
    @Test
    void eleventhRequestOfAnAddressInAnHourIsRefused() {
        for (int i = 0; i < 10; i++) {
            assertThat(request("nobody" + i + "@example.test", "X-Forwarded-For", "203.0.113." + i)
                            .status())
                    .isEqualTo(202);
        }
        // Not counted.
        assertRefused(request("no address"), 400, "VALIDATION_FAILED");

        var answer = request(EMAIL);

        assertRefused(answer, 429, "RATE_LIMITED");
        assertThat(Integer.parseInt(answer.headers().getFirst(HttpHeaders.RETRY_AFTER)))
                .isBetween(3500, 3600);
        assertThat(attempts()).containsExactly("RESET_ADDRESS 11");

        owner.update("UPDATE auth_throttle SET window_start = window_start - interval '1 hour'");
        assertThat(request(UNKNOWN).status()).isEqualTo(202);
        assertThat(attempts()).containsExactly("RESET_ADDRESS 1");
    }

    /** RL-5b (ID-08): 20 at once. */
    @Test
    void parallelRequestsDoNotPassTheLimit() throws Exception {
        var answers = parallel(20, number -> request("nobody" + number + "@example.test"));

        assertThat(answers.stream().filter(answer -> answer.status() == 202)).hasSize(10);
        assertThat(answers).extracting(Answer::status).containsOnly(202, 429);
    }

    /** RL-5c (ID-08): the client cannot see it, whatever way the address is written. */
    @Test
    void fourthEmailInAnHourIsNotSentAndNotMentioned(CapturedOutput output) throws Exception {
        for (var email : List.of(EMAIL, "AN@example.TEST", " An@Example.test ")) {
            assertThat(request(email).status()).isEqualTo(202);
        }
        MAIL.await(3);
        var before = state();

        var answer = request(EMAIL);

        assertThat(answer.status()).isEqualTo(202);
        assertThat(answer.headers().containsHeader(HttpHeaders.RETRY_AFTER)).isFalse();
        await("the worker has refused", () -> output.getOut().contains("too many requests for this account"));
        assertThat(MAIL.emails()).hasSize(3);
        // The last link still works: an attacker cannot end it by asking again and again.
        assertThat(state()).isEqualTo(before);

        owner.update("UPDATE auth_throttle SET window_start = window_start - interval '1 hour'");
        request(EMAIL);
        MAIL.await(4);
    }

    /** The link comes from the settings, whatever a client claims to have called. */
    @Test
    void headersOfTheClientDoNotChangeTheLink() throws Exception {
        request(
                EMAIL,
                "X-Forwarded-Host",
                "evil.example",
                "Forwarded",
                "host=evil.example",
                "Origin",
                "https://evil.example");

        assertThat(MAIL.await(1).text())
                .contains(SITE + "/reset-password#token=")
                .doesNotContain("evil");
    }

    @Test
    void oldRowsAreDeleted() {
        newToken(account);
        owner.update("UPDATE password_reset_token SET created_at = now() - interval '1 hour', expires_at = now()");
        newToken(account);
        owner.update(
                "INSERT INTO auth_throttle SELECT scope, sha256(age::bytea), now() - age::interval, 1"
                        + " FROM unnest(ARRAY['RESET_ADDRESS', 'RESET_ACCOUNT']) scope, unnest(ARRAY['59 minutes', '61 minutes']) age");

        for (var job : List.of("PasswordResetLimit.deleteEndedWindows", "ResetLinkWorker.deleteExpiredLinks")) {
            var tasks = schedule.getScheduledTasks().stream()
                    .filter(task -> task.toString().endsWith(job))
                    .toList();
            assertThat(tasks).as(job).hasSize(1);
            tasks.getFirst().getTask().getRunnable().run();
        }

        assertThat(openLinks()).isEqualTo(1);
        assertThat(attempts()).containsExactly("RESET_ACCOUNT 1", "RESET_ADDRESS 1");
    }

    /** What the browser sends besides the two values has no effect. */
    @Test
    void otherFieldsAreIgnored() {
        var token = newToken(account);
        browser.me();
        var answer = browser.send(
                HttpMethod.POST,
                "/api/v1/auth/password-resets",
                JsonMapper.shared()
                        .writeValueAsString(Map.of(
                                "token", token, "newPassword", NEW_PASSWORD, "role", "ADMIN", "email", UNKNOWN)));

        assertThat(answer.status()).isEqualTo(204);
        assertThat(sql.queryForList("SELECT role FROM user_role", String.class)).containsExactly("CUSTOMER");
        assertThat(sql.queryForList("SELECT email FROM user_account", String.class))
                .containsExactly(EMAIL);
    }
}
