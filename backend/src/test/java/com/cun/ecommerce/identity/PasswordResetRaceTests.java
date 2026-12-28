package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A reset at the same time as another change of the account: ID-13, ID-25 and ID-29. Locking an account (M7) and changing the
 * password (M2-06) do not exist yet, so their transactions are written here as designed in M2_PLAN.md, section 4.
 */
@Tag("database")
class PasswordResetRaceTests extends PasswordResetTestBase {

    /** Statements after the lock of the account. */
    enum Other {
        LOCK("UPDATE user_account SET status = 'LOCKED', security_version = security_version + 1", false),
        PASSWORD_CHANGE(
                "UPDATE user_account SET password_hash = '{bcrypt}changed', security_version = security_version + 1",
                true),
        NEW_LINK(
                "INSERT INTO password_reset_token (user_id, token_hash, expires_at)"
                        + " SELECT id, sha256('new'), now() + interval '30 minutes' FROM user_account",
                true);

        final String statement;
        final boolean endsLinks;

        Other(String statement, boolean endsLinks) {
            this.statement = statement;
            this.endsLinks = endsLinks;
        }
    }

    private void lockAccount() {
        sql.queryForList("SELECT id FROM user_account WHERE id = ? FOR NO KEY UPDATE", account);
    }

    private void apply(Other other) {
        if (other.endsLinks) {
            sql.update("DELETE FROM password_reset_token WHERE used_at IS NULL");
        }
        sql.update(other.statement);
    }

    /** The reset has passed its first check with a good link and waits. Then the other change commits. */
    @ParameterizedTest
    @EnumSource
    void otherChangeFirst(Other other) {
        var token = newToken(account);
        var waiting = transaction.execute(status -> {
            lockAccount();
            var answer = CompletableFuture.supplyAsync(() -> reset(token, NEW_PASSWORD));
            waitFor(1);
            apply(other);
            return answer;
        });

        assertRefused(waiting.orTimeout(20, TimeUnit.SECONDS).join(), 400, "RESET_LINK_INVALID");
        // Only what the other change has done.
        assertThat(version()).isEqualTo(other == Other.NEW_LINK ? 0 : 1);
        assertThat(storedHash()).isEqualTo(other == Other.PASSWORD_CHANGE ? "{bcrypt}changed" : HASH);
        assertThat(entries()).isEmpty();
        assertThat(openLinks()).isEqualTo(other == Other.PASSWORD_CHANGE ? 0 : 1);
    }

    /** The other change waits for the reset. */
    @ParameterizedTest
    @EnumSource
    void resetFirst(Other other) {
        browser.login(EMAIL, PASSWORD);
        var token = newToken(account);
        // Both wait for a third transaction, in this order.
        var both = transaction.execute(status -> {
            lockAccount();
            var reset = CompletableFuture.supplyAsync(() -> reset(token, NEW_PASSWORD));
            waitFor(1);
            var change = CompletableFuture.runAsync(() -> transaction.executeWithoutResult(inner -> {
                lockAccount();
                apply(other);
            }));
            waitFor(2);
            return List.of(reset, change);
        });
        both.forEach(it -> it.orTimeout(20, TimeUnit.SECONDS).join());

        assertThat(((Answer) both.getFirst().join()).status()).isEqualTo(204);
        assertThat(version()).isEqualTo(other == Other.NEW_LINK ? 1 : 2);
        assertThat(entries()).hasSize(1);
        assertThat(openLinks()).isEqualTo(other == Other.NEW_LINK ? 1 : 0);
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
    }

    /** ID-13: whatever the order, nobody who knew only the old password is logged in afterwards. */
    @RepeatedTest(15)
    void loginWithTheOldPasswordAtTheSameTime() throws Exception {
        var token = newToken(account);
        var old = new Browser(port);
        old.me();

        var results = parallel(2, number -> {
            if (number == 0) {
                return reset(token, NEW_PASSWORD);
            }
            // The reset calculates for about a quarter of a second.
            Thread.sleep((long) (Math.random() * 400));
            return old.login(EMAIL, PASSWORD);
        });

        assertThat(results.getFirst().status()).isEqualTo(204);
        assertThat(results.getLast().status()).isIn(200, 401);
        assertRefused(old.me(), 401, "UNAUTHENTICATED");
    }

    /** ID-25: a new link and the use of the old one, both by the application. */
    @RepeatedTest(5)
    void newLinkAtTheSameTime() throws Exception {
        var token = newToken(account);
        CompletableFuture<Answer> use = transaction.execute(status -> {
            lockAccount();
            var answer = CompletableFuture.supplyAsync(() -> reset(token, NEW_PASSWORD));
            request(EMAIL);
            waitFor(2);
            return answer;
        });

        int answer = use.orTimeout(20, TimeUnit.SECONDS).join().status();

        MAIL.await(1);
        assertThat(answer).isIn(204, 400);
        assertThat(version()).isEqualTo(answer == 204 ? 1 : 0);
        assertThat(openLinks()).isLessThanOrEqualTo(1);
    }

    private void waitFor(int statements) {
        try {
            // From another connection, because this one is inside the transaction.
            var outside = CompletableFuture.runAsync(() -> {
                try {
                    awaitWaiting(statements);
                } catch (InterruptedException error) {
                    throw new IllegalStateException(error);
                }
            });
            outside.get(30, TimeUnit.SECONDS);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }
}
