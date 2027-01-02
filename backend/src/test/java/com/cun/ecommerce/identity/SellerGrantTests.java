package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

import com.cun.fixture.ApiClient;
import com.cun.fixture.Browser;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.serializer.support.SerializingConverter;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;

/**
 * Who has the role SELLER in which session (SE-01 to SE-03 and SE-05 to SE-10 in docs/M3_PLAN.md). Somebody may have copied the ID
 * of a session before the shop was approved, so a session keeps the rights that its own login gave it, or fewer.
 */
@Tag("database")
@ExtendWith(OutputCaptureExtension.class)
class SellerGrantTests extends SellerTestBase {

    private static final String COOKIE = "__Host-CUN_SESSION=";

    private Browser copy(Browser browser) {
        var copy = new Browser(port);
        copy.cookies.putAll(browser.cookies);
        return copy;
    }

    private Browser loggedIn(String password) {
        var user = new Browser(port);
        assertLoggedIn(user.login(EMAIL, password));
        return user;
    }

    /** As a session of M2, which has no such value. */
    private void forgetGrant() {
        assertThat(owner.update("DELETE FROM spring_session_attributes WHERE attribute_name = 'sellerGrant'"))
                .isPositive();
    }

    private int grantsInSessions() {
        return sql.queryForObject(
                "SELECT count(*) FROM spring_session_attributes WHERE attribute_name = 'sellerGrant'", Integer.class);
    }

    // SE-01

    /** Fifty requests of somebody with a copy of the cookie, before, during and after the approval. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void openSessionStaysACustomer(boolean ofM2) throws Exception {
        browser.login(EMAIL, PASSWORD);
        browser.me();
        if (ofM2) {
            forgetGrant();
        }

        var answers = parallel(51, number -> {
            if (number == 0) {
                approve();
                return null;
            }
            return copy(browser).me();
        });

        assertThat(storedGrant()).isNotNull();
        answers.stream().skip(1).forEach(answer -> assertRoles(answer, "CUSTOMER"));
        assertCustomer(browser);
        assertThat(grantIn(browser, sql)).isEqualTo(ofM2 ? null : "none");
        assertThat(grantsInSessions()).isEqualTo(ofM2 ? 0 : 1);
    }

    /** SE-05: no time decides. Here the login seems to be later than the grant, as after a clock was set back. */
    @Test
    void loginTimeGivesNoRight() {
        browser.login(EMAIL, PASSWORD);
        approve();
        setSessionValue("loginTime", Instant.now().plus(Duration.ofHours(1)).toEpochMilli());

        assertCustomer(browser);
    }

    static Stream<Object> valuesWithoutRight() {
        return Stream.of("none", "", "true", "SELLER", UUID.randomUUID().toString(), true, 1);
    }

    @ParameterizedTest
    @MethodSource
    void valuesWithoutRight(Object value) {
        browser.login(EMAIL, PASSWORD);
        approve();
        setSessionValue("sellerGrant", value);

        assertCustomer(browser);
        assertThat(grantIn(browser, sql)).isEqualTo(value);
    }

    // SE-02

    @Test
    void newLoginGivesTheRoleToANewSessionOnly() {
        browser.login(EMAIL, PASSWORD);
        browser.me();
        setSessionValue("loginTime", Instant.now().minus(Duration.ofHours(11)).toEpochMilli());
        approve();
        var old = copy(browser);
        var before = Instant.now().toEpochMilli();

        assertRoles(browser.login(EMAIL, PASSWORD), "CUSTOMER", "SELLER");

        assertDifferent(browser.session(), old.session());
        assertSeller(browser);
        assertDifferent(browser.token(), old.token());
        assertThat((Long) sessionValue("loginTime")).isGreaterThanOrEqualTo(before);
        var mixed = copy(browser);
        mixed.cookies.put("XSRF-TOKEN", old.token());
        assertRefused(
                send(mixed, HttpMethod.PATCH, "/api/v1/me", Map.of("displayName", "X")), 403, "CSRF_TOKEN_INVALID");
        // Late, and without an effect on the cookies of the browser.
        var late = old.me();
        assertRefused(late, 401, "UNAUTHENTICATED");
        assertThat(cookiesOf(late)).isEmpty();
        assertThat(sessions()).isEqualTo(1);
    }

    @Test
    void otherDevicesKeepTheirOwnRights() {
        browser.login(EMAIL, PASSWORD);
        approve();

        assertSeller(loggedIn(PASSWORD));

        assertCustomer(browser);
        assertThat(version()).isZero();
    }

    // SE-03

    @ParameterizedTest
    @ValueSource(strings = {"TABLE user_role RENAME TO gone", "TABLE user_role RENAME COLUMN grant_id TO gone"})
    void databaseErrorIsNoGuess(String change) {
        approve();
        browser.login(EMAIL, PASSWORD);
        owner.execute("ALTER " + change);
        try {
            assertRefused(browser.me(), 500, "INTERNAL_ERROR");
        } finally {
            owner.execute(
                    change.contains("COLUMN")
                            ? "ALTER TABLE user_role RENAME COLUMN gone TO grant_id"
                            : "ALTER TABLE gone RENAME TO user_role");
        }
        assertSeller(browser);
    }

    // SE-05: the one query after the calculation decides

    @Test
    void grantCommittedDuringTheCalculationCounts() {
        doAnswer(call -> {
                    var correct = call.callRealMethod();
                    approve();
                    return correct;
                })
                .doCallRealMethod()
                .when(passwords)
                .matches(anyString(), any());

        assertRoles(browser.login(EMAIL, PASSWORD), "CUSTOMER", "SELLER");
        assertSeller(browser);
    }

    @Test
    void grantThatIsNotCommittedDoesNotCountLaterEither() {
        transaction.executeWithoutResult(status -> {
            grant();
            // In another thread, so not in this transaction. It does not wait for the lock.
            assertRoles(
                    CompletableFuture.supplyAsync(() -> browser.login(EMAIL, PASSWORD), THREADS)
                            .orTimeout(20, TimeUnit.SECONDS)
                            .join(),
                    "CUSTOMER");
        });

        assertThat(storedGrant()).isNotNull();
        assertCustomer(browser);
        assertThat(grantIn(browser, sql)).isEqualTo("none");
    }

    /** After the query, before the session is stored. */
    @Test
    void grantCommittedAfterTheQueryDoesNotCount() {
        afterNextLogin(this::approve);

        assertRoles(browser.login(EMAIL, PASSWORD), "CUSTOMER");
        assertCustomer(browser);
        assertThat(grantIn(browser, sql)).isEqualTo("none");
    }

    @Test
    void roleRemovedAfterTheQueryGivesNothing() {
        approve();
        afterNextLogin(this::removeSeller);

        // The answer describes the moment of the query. Nothing was allowed with it.
        assertRoles(browser.login(EMAIL, PASSWORD), "CUSTOMER", "SELLER");
        assertCustomer(browser);
    }

    private void afterNextLogin(Runnable action) {
        doAnswer(call -> {
                    var login = call.callRealMethod();
                    action.run();
                    return login;
                })
                .doCallRealMethod()
                .when(logins)
                .login(anyString(), anyString(), anyString());
    }

    @Test
    void undoneGrantLeavesNothing() {
        transaction.executeWithoutResult(status -> {
            grant();
            status.setRollbackOnly();
        });

        assertThat(sql.queryForList("SELECT role FROM user_role WHERE user_id = ?", String.class, account))
                .containsExactly("CUSTOMER");
        assertRoles(browser.login(EMAIL, PASSWORD), "CUSTOMER");
        assertThat(grantIn(browser, sql)).isEqualTo("none");
    }

    // SE-06

    /** The version stays the same on purpose: the grant alone must be enough. */
    @Test
    void roleThatIsGrantedAgainIsAnotherGrant() {
        approve();
        browser.login(EMAIL, PASSWORD);
        assertSeller(browser);
        var first = storedGrant();

        removeSeller();
        assertCustomer(browser);
        approve();

        assertDifferent(storedGrant().toString(), first.toString());
        assertThat(version()).isZero();
        assertCustomer(browser);
        assertSeller(loggedIn(PASSWORD));
    }

    // SE-07, SE-09: password change and reset

    @Test
    void passwordChangeDoesNotMakeASeller() {
        browser.login(EMAIL, PASSWORD);
        approve();

        assertThat(changePassword(browser, PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);

        assertCustomer(browser);
        assertThat(grantIn(browser, sql)).isEqualTo("none");
        assertRoles(browser.login(EMAIL, NEW_PASSWORD), "CUSTOMER", "SELLER");
        assertSeller(browser);
    }

    /** The password is changed, the new session is not stored yet. */
    @Test
    void approvalBeforeTheNewSessionDoesNotMakeASeller() {
        browser.login(EMAIL, PASSWORD);
        doAnswer(call -> {
                    var version = call.callRealMethod();
                    approve();
                    return version;
                })
                .doCallRealMethod()
                .when(profile)
                .changePassword(any(), anyString(), anyString());

        assertThat(changePassword(browser, PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);

        assertThat(storedGrant()).isNotNull();
        assertCustomer(browser);
    }

    /** Both change the same account, so one waits. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void passwordChangeAndApprovalAtOnce(boolean approvalFirst) throws Exception {
        browser.login(EMAIL, PASSWORD);
        browser.me();
        if (approvalFirst) {
            CompletableFuture<ApiClient.Answer> change = transaction.execute(status -> {
                grant();
                var running =
                        CompletableFuture.supplyAsync(() -> changePassword(browser, PASSWORD, NEW_PASSWORD), THREADS);
                waitFor(1);
                return running;
            });
            assertThat(result(change).status()).isEqualTo(204);
        } else {
            CompletableFuture<Void> approval = transaction.execute(status -> {
                lockAccount();
                var change =
                        CompletableFuture.supplyAsync(() -> changePassword(browser, PASSWORD, NEW_PASSWORD), THREADS);
                waitFor(1);
                var second = CompletableFuture.runAsync(this::approve, THREADS);
                waitFor(2);
                return CompletableFuture.allOf(
                        change.thenAccept(answer -> assertThat(answer.status()).isEqualTo(204)), second);
            });
            result(approval);
        }

        assertThat(storedGrant()).isNotNull();
        assertThat(version()).isEqualTo(1);
        assertCustomer(browser);
        assertThat(grantIn(browser, sql)).isEqualTo("none");
    }

    @Test
    void sellerStaysASellerAfterAPasswordChange() {
        approve();
        browser.login(EMAIL, PASSWORD);
        var almost = Instant.now().minus(Duration.ofHours(12)).plusSeconds(60).toEpochMilli();
        setSessionValue("loginTime", almost);

        assertThat(changePassword(browser, PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);

        assertSeller(browser);
        assertThat(sessionValue("loginTime")).isEqualTo(almost);
    }

    /** What is copied is the old value, not the role. */
    @Test
    void passwordChangeDoesNotRepairAnOldGrant() {
        approve();
        browser.login(EMAIL, PASSWORD);
        removeSeller();
        approve();

        assertThat(changePassword(browser, PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);

        assertCustomer(browser);
    }

    @Test
    void passwordChangeOfASessionOfM2StoresNone() {
        browser.login(EMAIL, PASSWORD);
        forgetGrant();
        approve();

        assertThat(changePassword(browser, PASSWORD, NEW_PASSWORD).status()).isEqualTo(204);

        assertCustomer(browser);
        assertThat(grantIn(browser, sql)).isEqualTo("none");
    }

    @Test
    void resetAndLogoutEndASellerSession() {
        approve();
        browser.login(EMAIL, PASSWORD);
        var other = loggedIn(PASSWORD);
        assertThat(other.logout().status()).isEqualTo(204);
        assertSeller(browser);

        assertThat(reset(newToken(account), NEW_PASSWORD).status()).isEqualTo(204);

        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertSeller(loggedIn(NEW_PASSWORD));
    }

    // SE-08

    @Test
    void grantIsOnlyInTheDatabase(CapturedOutput output) {
        approve();
        var grant = storedGrant().toString();
        var answers = Stream.of(
                browser.login(EMAIL, PASSWORD),
                browser.me(),
                send(browser, HttpMethod.PATCH, "/api/v1/me", Map.of("displayName", "B")),
                changePassword(browser, "wrong-violet-kettle", NEW_PASSWORD),
                changePassword(browser, PASSWORD, NEW_PASSWORD),
                browser.me(),
                new ApiClient(port).get("/api/v1/seller/shop", "Cookie", COOKIE + browser.session()));
        answers.forEach(answer -> assertHidden(answer.body() + answer.headers(), grant));
        // With the statement and the error of the database in the log.
        owner.execute("ALTER TABLE user_role RENAME TO gone");
        try {
            var broken = browser.me();
            assertRefused(broken, 500, "INTERNAL_ERROR");
            assertHidden(broken.body() + broken.headers(), grant);
        } finally {
            owner.execute("ALTER TABLE gone RENAME TO user_role");
        }

        assertSeller(browser);
        assertHidden(output, grant);
        assertThat(sql.queryForList("SELECT a::text FROM audit_log a", String.class))
                .isNotEmpty()
                .allSatisfy(entry -> assertHidden(entry, grant));
    }

    // SE-10: what the database does itself

    /** The first case is a known limit: cun_app may insert, and a session of M2 has no such value yet. The application never does. */
    @Test
    void databaseIsOnlyTheSecondGuard() {
        browser.login(EMAIL, PASSWORD);
        approve();
        var insert = "INSERT INTO spring_session_attributes SELECT primary_id, 'sellerGrant', ? FROM spring_session";
        var grant = new SerializingConverter().convert(storedGrant().toString());

        assertThat(stateOf(insert, grant))
                .as("a new session has the value already")
                .isEqualTo("23505");
        assertThat(stateOf("UPDATE spring_session_attributes SET attribute_bytes = ?", grant))
                .isEqualTo("42501");
        assertThat(stateOf("DELETE FROM spring_session_attributes")).isEqualTo("42501");
        assertCustomer(browser);

        forgetGrant();
        assertThat(sql.update(insert, grant)).isEqualTo(1);
        assertSeller(browser);
    }

    private String stateOf(String statement, Object... values) {
        var error = catchThrowableOfType(DataAccessException.class, () -> sql.update(statement, values));
        assertThat(error).as(statement).isNotNull();
        return ((SQLException) error.getMostSpecificCause()).getSQLState();
    }
}
