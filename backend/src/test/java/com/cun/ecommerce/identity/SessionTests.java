package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.ApiClient;
import com.cun.fixture.Browser;
import com.cun.fixture.TestDatabase;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.transaction.support.TransactionTemplate;

/** From login to logout: content, cookies, length, and what ends a session. */
@ExtendWith(OutputCaptureExtension.class)
@Tag("database")
class SessionTests extends LoginTestBase {

    private static final String COOKIE = "__Host-CUN_SESSION";
    private static final String UUID_FORM = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";

    @Autowired
    TransactionTemplate transaction;

    // Content and cookies

    @Test
    void sessionHoldsThreePlainValuesAndNothingElse() {
        var before = Instant.now().toEpochMilli();
        browser.login(EMAIL, PASSWORD);

        assertThat(sql.queryForList("SELECT attribute_name FROM spring_session_attributes ORDER BY 1", String.class))
                .containsExactly("accountId", "loginTime", "securityVersion");
        assertThat(sessionValue("accountId")).isEqualTo(account.toString());
        assertThat(sessionValue("securityVersion")).isEqualTo(0);
        assertThat((Long) sessionValue("loginTime"))
                .isBetween(before, Instant.now().toEpochMilli());
        var row = sql.queryForMap("SELECT * FROM spring_session");
        assertThat(row).containsEntry("principal_name", null).containsEntry("max_inactive_interval", 1800);
        var stored = new StringBuilder(row.toString());
        sql.queryForList("SELECT attribute_bytes FROM spring_session_attributes", byte[].class)
                .forEach(bytes -> stored.append(new String(bytes, StandardCharsets.ISO_8859_1)));
        assertThat(stored)
                .contains(account.toString())
                .doesNotContain(EMAIL, PASSWORD, HASH, "bcrypt", "CUSTOMER", "springframework", "com.cun");
    }

    /** The settings of production. No HTTPS here: the client of the test sends secure cookies anyway. */
    @Test
    void cookiesOfProductionAreSecure() {
        var guest = browser.me().headers().getOrEmpty(HttpHeaders.SET_COOKIE);
        assertThat(guest)
                .singleElement()
                .asString()
                .matches("XSRF-TOKEN=" + UUID_FORM + "; Path=/; Secure; SameSite=Lax");

        var login = browser.login(EMAIL, PASSWORD).headers().getOrEmpty(HttpHeaders.SET_COOKIE);
        assertThat(login).hasSize(2);
        assertThat(login)
                .filteredOn(cookie -> cookie.startsWith(COOKIE))
                .singleElement()
                .asString()
                .matches(COOKIE + "=" + UUID_FORM + "; Path=/; Secure; HttpOnly; SameSite=Lax");
        assertThat(login).anyMatch(cookie -> cookie.startsWith("XSRF-TOKEN=; Expires=Thu, 01 Jan 1970"));

        browser.me();
        var logout = browser.logout().headers().getOrEmpty(HttpHeaders.SET_COOKIE);
        assertThat(logout).hasSize(2);
        // A browser deletes a cookie with this prefix only if these are the same.
        assertThat(logout)
                .filteredOn(cookie -> cookie.startsWith(COOKIE))
                .singleElement()
                .asString()
                .startsWith(COOKIE + "=; Max-Age=0;")
                .contains("; Path=/;", "; Secure;", "; HttpOnly;", "; SameSite=Lax")
                .doesNotContain("Domain");
    }

    /** With the profile of "spring-boot:run" and the containers. Also a restart: the first application's session is still good. */
    @Test
    void localProfileNeedsNoHttpsAndSessionsSurviveARestart() {
        browser.login(EMAIL, PASSWORD);
        var settings = Stream.concat(
                        TestDatabase.settings().entrySet().stream().map(it -> "--" + it.getKey() + "=" + it.getValue()),
                        Stream.of("--server.port=0"))
                .toArray(String[]::new);

        try (var second = new SpringApplicationBuilder(CunApplication.class)
                .profiles("local-http")
                .run(settings)) {
            var port = second.getEnvironment().getProperty("local.server.port", Integer.class);
            var other = new Browser(port);
            var guest = other.me();
            var login = other.login(EMAIL, PASSWORD);

            assertThat(guest.headers().getFirst(HttpHeaders.SET_COOKIE)).doesNotContain("Secure");
            assertThat(login.headers().getOrEmpty(HttpHeaders.SET_COOKIE))
                    .filteredOn(cookie -> cookie.startsWith("CUN_SESSION="))
                    .singleElement()
                    .asString()
                    .matches("CUN_SESSION=" + UUID_FORM + "; Path=/; HttpOnly; SameSite=Lax");
            assertThat(new ApiClient(port)
                            .get("/api/v1/auth/me", "Cookie", "CUN_SESSION=" + browser.session())
                            .status())
                    .isEqualTo(200);
        }
    }

    @Test
    void guestsGetNoSession() {
        browser.me();
        browser.login(EMAIL, "another-violet-kettle");
        browser.send(HttpMethod.POST, "/api/v1/auth/logout", null);
        new ApiClient(port).get("/api/actuator/health");
        new ApiClient(port).get("/api/v1/unknown");

        assertThat(sessions()).isZero();
        assertThat(browser.session()).isNull();
    }

    /** Guests, not errors of the server. The second is a zero byte in base64, which PostgreSQL would refuse. */
    @ParameterizedTest
    @ValueSource(strings = {"x", "AAAA", "%00", "'", "\"quoted\"", "00000000-0000-0000-0000-000000000000"})
    void madeUpCookieIsAGuest(String value) {
        assertThat(meWith(value)).isEqualTo(401);
        assertThat(meWith(value.repeat(50))).isEqualTo(401);
        assertThat(sessions()).isZero();
    }

    @Test
    void sessionIdIsAcceptedAndShownInTheCookieOnly() {
        var answer = browser.login(EMAIL, PASSWORD);
        var id = browser.session();
        var api = new ApiClient(port);

        assertThat(answer.body()).doesNotContain(id);
        assertThat(browser.me().body() + browser.me().headers()).doesNotContain(id);
        assertThat(api.get("/api/v1/auth/me?" + COOKIE + "=" + id).status()).isEqualTo(401);
        assertThat(api.get("/api/v1/auth/me;" + COOKIE + "=" + id).status()).isEqualTo(400);
        assertThat(api.get("/api/v1/auth/me", "X-Auth-Token", id).status()).isEqualTo(401);
    }

    // New ID

    /** ID-05: an attacker who prepares a cookie learns nothing, whether the session exists or not. */
    @Test
    void preparedSessionIsNotUsed() {
        var invented = "11111111-1111-4111-8111-111111111111";
        browser.cookies.put(COOKIE, invented);
        assertLoggedIn(browser.login(EMAIL, PASSWORD));
        assertThat(browser.session()).isNotEqualTo(invented);
        assertThat(meWith(invented)).isEqualTo(401);

        account("attacker@example.test", HASH);
        var attacker = new Browser(port);
        attacker.login("attacker@example.test", PASSWORD);
        var prepared = attacker.session();
        var victim = new Browser(port);
        victim.cookies.put(COOKIE, prepared);
        assertThat(victim.login(EMAIL, PASSWORD).json()).containsEntry("email", EMAIL);

        assertThat(victim.session()).isNotEqualTo(prepared);
        assertThat(meWith(prepared)).isEqualTo(401);
    }

    @Test
    void secondLoginReplacesTheSessionOfThisBrowserOnly() {
        var other = new Browser(port);
        other.login(EMAIL, PASSWORD);
        browser.login(EMAIL, PASSWORD);
        var first = browser.session();

        assertLoggedIn(browser.login(EMAIL, PASSWORD));

        assertThat(browser.session()).isNotEqualTo(first);
        assertThat(meWith(first)).isEqualTo(401);
        assertLoggedIn(browser.me());
        assertLoggedIn(other.me());
        assertThat(sessions()).isEqualTo(2);
    }

    /** A wrong password must not log out who is logged in: another person at this computer could do it. */
    @Test
    void failedLoginLeavesTheSessionAlone() {
        browser.login(EMAIL, PASSWORD);

        assertRefused(browser.login(EMAIL, "another-violet-kettle"), 401, "INVALID_CREDENTIALS");

        assertLoggedIn(browser.me());
    }

    // End

    /** ID-06. The replay is refused as a guest: the token pair is still formed correctly, but nobody is logged in. */
    @Test
    void logoutEndsThisSessionForEveryCopyOfItsCookie() {
        var other = new Browser(port);
        other.login(EMAIL, PASSWORD);
        browser.login(EMAIL, PASSWORD);
        browser.me();
        var copy = new Browser(port);
        copy.cookies.putAll(browser.cookies);

        var answer = browser.logout();

        assertThat(answer.status()).isEqualTo(204);
        assertThat(answer.body()).isNull();
        assertThat(browser.cookies).isEmpty();
        assertRefused(copy.logout(), 401, "UNAUTHENTICATED");
        assertRefused(copy.me(), 401, "UNAUTHENTICATED");
        assertLoggedIn(other.me());
        assertThat(sessions()).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT count(*) FROM spring_session_attributes", Integer.class))
                .isEqualTo(3);
    }

    /** A request has read the session, then the logout deletes it, then the request ends and saves the session. */
    @Test
    void runningRequestDoesNotBringALoggedOutSessionBack() throws Exception {
        browser.login(EMAIL, PASSWORD);
        browser.me();
        var id = browser.session();
        var held = new HeldRequest(id);

        assertThat(browser.logout().status()).isEqualTo(204);

        assertThat(held.finish()).isEqualTo(200);
        assertThat(sessions()).isZero();
        assertThat(meWith(id)).isEqualTo(401);
    }

    /** The same with a second login. If it only changed the ID, the running request would write the old one back. */
    @Test
    void runningRequestDoesNotBringAReplacedSessionBack() throws Exception {
        browser.login(EMAIL, PASSWORD);
        browser.me();
        var id = browser.session();
        var held = new HeldRequest(id);

        assertLoggedIn(browser.login(EMAIL, PASSWORD));

        assertThat(held.finish()).isEqualTo(200);
        assertThat(meWith(id)).isEqualTo(401);
        assertLoggedIn(browser.me());
    }

    @Test
    void idleSessionEndsAfter30Minutes() {
        browser.login(EMAIL, PASSWORD);

        makeIdle(Duration.ofMinutes(29));
        assertLoggedIn(browser.me());
        // The request has started the time again.
        makeIdle(Duration.ofMinutes(29));
        assertLoggedIn(browser.me());

        makeIdle(Duration.ofMinutes(30));
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertThat(sessions()).isZero();
    }

    @Test
    void sessionEnds12HoursAfterTheLoginHoweverActive() {
        browser.login(EMAIL, PASSWORD);
        var almost = Instant.now().minus(Duration.ofHours(12)).plusSeconds(60).toEpochMilli();
        setSessionValue("loginTime", almost);

        assertLoggedIn(browser.me());
        assertThat(sessionValue("loginTime")).isEqualTo(almost);

        setSessionValue("loginTime", Instant.now().minus(Duration.ofHours(12)).toEpochMilli());
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertThat(sessions()).isZero();
        assertThat(browser.session()).isNull();
    }

    @Test
    void changedVersionEndsAllSessionsAtTheNextRequest() {
        var other = new Browser(port);
        other.login(EMAIL, PASSWORD);
        browser.login(EMAIL, PASSWORD);

        changePassword(HASH);

        assertThat(sessions()).isEqualTo(2);
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertRefused(other.me(), 401, "UNAUTHENTICATED");
        assertLoggedIn(browser.login(EMAIL, PASSWORD));
    }

    @Test
    void lockEndsTheSessionAlsoWithoutANewVersion() {
        browser.login(EMAIL, PASSWORD);
        setStatus("LOCKED");

        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
    }

    /** ID-22 */
    @Test
    void changeThatIsUndoneEndsNoSession() {
        browser.login(EMAIL, PASSWORD);

        transaction.executeWithoutResult(status -> {
            changePassword(hash("another-violet-kettle"));
            status.setRollbackOnly();
        });

        assertThat(sql.queryForMap("SELECT security_version, password_hash FROM user_account"))
                .containsEntry("security_version", 0)
                .containsEntry("password_hash", HASH);
        assertLoggedIn(browser.me());
    }

    @Test
    void rolesComeFromTheDatabaseInEveryRequest() {
        browser.login(EMAIL, PASSWORD);

        owner.update("INSERT INTO user_role (user_id, role) VALUES (?, 'SELLER')", account);
        assertThat(browser.me().json()).containsEntry("roles", List.of("CUSTOMER", "SELLER"));

        owner.update("DELETE FROM user_role WHERE role = 'SELLER'");
        assertThat(browser.me().json()).containsEntry("roles", List.of("CUSTOMER"));
    }

    /** ID-24: neither the old rights nor those of a guest. The session is fine again when the database is. */
    @ParameterizedTest
    @ValueSource(strings = {"user_account", "spring_session"})
    void databaseErrorEndsTheRequest(String table, CapturedOutput output) {
        browser.login(EMAIL, PASSWORD);
        owner.execute("ALTER TABLE " + table + " RENAME TO gone");
        try {
            assertRefused(browser.me(), 500, "INTERNAL_ERROR");
            var unknown = new ApiClient(port).get("/api/v1/unknown", "Cookie", COOKIE + "=" + browser.session());
            assertThat(unknown.status()).isEqualTo(500);
            assertThat(unknown.json()).containsEntry("code", "INTERNAL_ERROR");
        } finally {
            owner.execute("ALTER TABLE gone RENAME TO " + table);
        }
        assertThat(output).contains("SQLState 42P01").doesNotContain(browser.session());
        assertLoggedIn(browser.me());
    }

    /** Values of another release, or from somebody who writes to the table. */
    @Test
    void sessionWithOtherValuesIsNoLogin() {
        browser.login(EMAIL, PASSWORD);
        setSessionValue("securityVersion", "0");

        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertThat(sessions()).isZero();
    }

    // CSRF

    /** ID-07 */
    @Test
    void csrfTokenIsNewAfterLoginAndAfterLogout() {
        browser.me();
        var ofGuest = browser.token();
        browser.login(EMAIL, PASSWORD);
        assertThat(browser.token()).isNull();

        // Without a token, and with the old one, which the browser no longer has as a cookie.
        assertRefused(browser.send(HttpMethod.POST, "/api/v1/auth/logout", null), 403, "CSRF_TOKEN_INVALID");
        browser.cookies.remove("XSRF-TOKEN");
        assertRefused(
                browser.send(HttpMethod.POST, "/api/v1/auth/logout", null, "X-XSRF-TOKEN", ofGuest),
                403,
                "CSRF_TOKEN_INVALID");

        browser.cookies.remove("XSRF-TOKEN");
        assertLoggedIn(browser.me());
        var ofUser = browser.token();
        assertThat(ofUser).isNotNull().isNotEqualTo(ofGuest);
        assertThat(browser.logout().status()).isEqualTo(204);

        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertThat(browser.token()).isNotNull().isNotIn(ofGuest, ofUser);
        assertThat(sessions()).isZero();
    }

    @Test
    void loginNeedsACsrfToken() {
        var answer = browser.send(
                HttpMethod.POST,
                "/api/v1/auth/login",
                "{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}");

        assertRefused(answer, 403, "CSRF_TOKEN_INVALID");
        assertThat(sessions()).isZero();
        assertThat(attempts()).isEmpty();
    }

    /** Nothing else is open, only because somebody is logged in. */
    @Test
    void everythingElseIsDeniedWithALogin() {
        browser.login(EMAIL, PASSWORD);
        for (var path : List.of("/api/v1/unknown", "/api/actuator/env", "/api/v1/auth/login", "/api/v1/admin/users")) {
            var answer = new ApiClient(port).get(path, "Cookie", COOKIE + "=" + browser.session());
            assertThat(answer.status()).as(path).isEqualTo(403);
            assertThat(answer.json()).containsEntry("code", "ACCESS_DENIED");
        }
    }

    private int meWith(String sessionId) {
        return new ApiClient(port)
                .get("/api/v1/auth/me", "Cookie", COOKIE + "=" + sessionId)
                .status();
    }

    private void makeIdle(Duration time) {
        assertThat(owner.update(
                        "UPDATE spring_session SET last_access_time = last_access_time - ?, expiry_time = expiry_time - ?",
                        time.toMillis(),
                        time.toMillis()))
                .isEqualTo(1);
    }

    /** GET /auth/me that stops after it has read the session and the account. */
    private class HeldRequest {

        private final CountDownLatch release = new CountDownLatch(1);
        private final CompletableFuture<Integer> status;

        HeldRequest(String sessionId) throws InterruptedException {
            var running = new CountDownLatch(1);
            doAnswer(call -> {
                        var result = call.callRealMethod();
                        running.countDown();
                        assertThat(release.await(20, TimeUnit.SECONDS)).isTrue();
                        return result;
                    })
                    .doCallRealMethod()
                    .when(logins)
                    .accountOfSession(any(), anyInt());
            status = CompletableFuture.supplyAsync(() -> meWith(sessionId));
            assertThat(running.await(20, TimeUnit.SECONDS)).isTrue();
        }

        int finish() throws Exception {
            release.countDown();
            return status.get(20, TimeUnit.SECONDS);
        }
    }
}
