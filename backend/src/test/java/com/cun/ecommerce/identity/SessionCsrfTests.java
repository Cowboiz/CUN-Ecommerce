package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.ApiClient;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.TestDatabase;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;

/** ID-07, and what a late answer of an ended session does to the browser. No failure prints a token or a session ID. */
@ExtendWith(OutputCaptureExtension.class)
@Tag("database")
class SessionCsrfTests extends LoginTestBase {

    private static final String ME = "/api/v1/auth/me";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final String CREDENTIALS = "{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}";
    private static final String INVENTED = "11111111-1111-4111-8111-111111111111";
    private static final String JSON = "application/json";
    private static final String FORM = "application/x-www-form-urlencoded";
    private static final String DELETED = "__Host-CUN_SESSION=; Max-Age=0;";

    // Which token is valid

    /** Every pair is formed correctly: the cookie and the header are the same. */
    @Test
    void onlyTheTokenOfThisSessionIsValid(CapturedOutput output) {
        browser.me();
        var ofGuest = browser.token();
        logIn(browser);
        var session = browser.session();
        var other = new Browser(port);
        logIn(other);
        assertDifferent(browser.token(), ofGuest);
        assertDifferent(browser.token(), other.token());

        for (var wrong : List.of(ofGuest, INVENTED, other.token(), session)) {
            assertCsrfError(change(LOGOUT, null, session, wrong, wrong));
            // Also not to replace this session by another one.
            assertCsrfError(change(LOGIN, CREDENTIALS, session, wrong, wrong));
        }
        assertCsrfError(change(LOGOUT, null, session, browser.token(), null));
        assertCsrfError(change(LOGOUT, null, session, browser.token(), ""));
        assertCsrfError(change(LOGOUT, null, session, browser.token(), ofGuest));

        assertThat(sessions()).isEqualTo(2);
        assertThat(attempts()).isEmpty();
        assertHidden(output, ofGuest, session, browser.token(), other.token());
        assertThat(browser.logout().status()).isEqualTo(204);
        assertLoggedIn(other.me());
    }

    /** The cookie proves nothing, so it does not matter. Somebody else may have written it. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void headerWithTheTokenIsEnough(boolean cookie) {
        logIn(browser);

        assertThat(change(LOGOUT, null, browser.session(), cookie ? INVENTED : null, browser.token())
                        .status())
                .isEqualTo(204);
    }

    @Test
    void tokenOfTheFirstSessionIsUselessForTheSecond() {
        logIn(browser);
        var session = browser.session();
        var token = browser.token();
        logIn(browser);

        assertCsrfError(change(LOGOUT, null, browser.session(), token, token));
        // The ended session with its own token: nobody.
        assertRefused(change(LOGOUT, null, session, token, token), 401, "UNAUTHENTICATED");

        assertLoggedIn(browser.me());
        assertThat(sessions()).isEqualTo(1);
    }

    @Test
    void loginAndLogoutEndTheToken() {
        logIn(browser);
        var first = browser.token();

        assertThat(cookiesOf(browser.login(EMAIL, PASSWORD))).anyMatch(it -> it.startsWith("XSRF-TOKEN=; "));
        // Without a token the browser cannot change anything, with the next one it can.
        assertCsrfError(browser.send(HttpMethod.POST, LOGOUT, null));
        browser.me();
        var second = browser.token();
        assertDifferent(first, second);
        assertThat(browser.logout().status()).isEqualTo(204);
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertDifferent(first, browser.token());
        assertDifferent(second, browser.token());
    }

    @Test
    void guestStillNeedsAPairAndGetsNoSession() {
        assertCsrfError(change(LOGIN, CREDENTIALS, null, null, INVENTED));
        assertCsrfError(change(LOGIN, CREDENTIALS, null, INVENTED, null));
        assertCsrfError(change(LOGIN, CREDENTIALS, null, INVENTED, INVENTED.replace('1', '2')));
        assertCsrfError(change("/api/v1/auth/register", CREDENTIALS, null, null, null));

        browser.me();
        assertThat(sessions()).isZero();
        assertLoggedIn(browser.login(EMAIL, PASSWORD));
    }

    @Test
    void tokenIsValidAfterARestart() {
        logIn(browser);
        var settings = Stream.concat(
                        TestDatabase.settings().entrySet().stream().map(it -> "--" + it.getKey() + "=" + it.getValue()),
                        Stream.of("--server.port=0"))
                .toArray(String[]::new);

        try (var second = new SpringApplicationBuilder(CunApplication.class).run(settings)) {
            var restarted = new Browser(second.getEnvironment().getProperty("local.server.port", Integer.class));
            restarted.cookies.putAll(browser.cookies);

            restarted.cookies.put("XSRF-TOKEN", INVENTED);
            assertCsrfError(restarted.send(HttpMethod.POST, LOGOUT, null));
            restarted.cookies.putAll(browser.cookies);
            assertThat(cookiesOf(restarted.me())).isEmpty();
            assertThat(restarted.logout().status()).isEqualTo(204);
        }
        assertThat(sessions()).isZero();
    }

    /** From a release before the token, or changed by somebody who writes to the table. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void sessionWithoutATokenNeedsANewLogin(boolean missing) {
        logIn(browser);
        if (missing) {
            assertThat(owner.update("DELETE FROM spring_session_attributes WHERE attribute_name = 'csrfToken'"))
                    .isEqualTo(1);
        } else {
            setSessionValue("csrfToken", 5);
        }

        // The old token, and a pair that would be enough for a guest.
        assertCsrfError(browser.send(HttpMethod.POST, LOGOUT, null));
        assertCsrfError(change(LOGIN, CREDENTIALS, browser.session(), INVENTED, INVENTED));
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");

        assertThat(sessions()).isZero();
        logIn(browser);
    }

    /** With a pair that is enough for a guest. Registration needs no login, so nothing after the CSRF check would stop it. */
    @ParameterizedTest
    @ValueSource(strings = {"spring_session", "spring_session_attributes"})
    void databaseErrorMakesNobodyAGuest(String table) {
        logIn(browser);
        var newAccount = "{\"email\":\"new@example.test\",\"password\":\"" + PASSWORD + "\",\"displayName\":\"New\"}";
        owner.execute("ALTER TABLE " + table + " RENAME TO gone");
        try {
            assertRefused(
                    change("/api/v1/auth/register", newAccount, browser.session(), INVENTED, INVENTED),
                    500,
                    "INTERNAL_ERROR");
        } finally {
            owner.execute("ALTER TABLE gone RENAME TO " + table);
        }
        assertThat(sql.queryForObject("SELECT count(*) FROM user_account", Integer.class))
                .isEqualTo(1);
        assertThat(attempts()).isEmpty();
        assertLoggedIn(browser.me());
    }

    // Only the header

    /** Spring would accept the masked form in a parameter. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void parameterIsNoToken(boolean masked) {
        browser.me();
        var ofGuest = parameter(browser.token(), masked);
        var guest = browser.token();
        assertCsrfError(change(LOGIN + "?" + ofGuest, CREDENTIALS, null, guest, null));
        assertCsrfError(send(LOGIN, ofGuest, FORM, null, guest, null));

        logIn(browser);
        var parameter = parameter(browser.token(), masked);
        assertCsrfError(change(LOGOUT + "?" + parameter, null, browser.session(), browser.token(), null));
        assertCsrfError(
                change(LOGOUT + "?X-XSRF-TOKEN=" + browser.token(), null, browser.session(), browser.token(), null));
        assertCsrfError(send(LOGOUT, parameter, FORM, browser.session(), browser.token(), null));
        assertCsrfError(send(
                LOGOUT, "{\"_csrf\":\"" + browser.token() + "\"}", JSON, browser.session(), browser.token(), null));
        assertLoggedIn(browser.me());
    }

    // The cookie

    /** A late answer may have overwritten it. Then a change fails, and the documented GET /auth/me repairs it. */
    @Test
    void wrongCookieIsRepaired() {
        logIn(browser);
        var right = browser.token();
        browser.cookies.put("XSRF-TOKEN", INVENTED);

        assertCsrfError(browser.send(HttpMethod.POST, LOGOUT, null));
        assertThat(cookiesOf(browser.me())).containsExactly("XSRF-TOKEN=ID; Path=/; Secure; SameSite=Lax");

        assertThat(right.equals(browser.token())).isTrue();
        assertThat(cookiesOf(browser.me())).isEmpty();
        assertThat(browser.logout().status()).isEqualTo(204);
    }

    // Late answers. The database is never wrong here; the question is which cookies the browser has at the end.

    @Test
    void lateAnswerOfAReplacedSessionChangesNoCookie() throws Exception {
        assertThat(lateAnswer(() -> {}, browser::me, 200)).isEmpty();

        assertUsable();
    }

    /** Its token cookie was missing or wrong, too: still nothing, neither the old token nor one for a guest. */
    @ParameterizedTest
    @ValueSource(strings = {"same", "missing", "other"})
    void lateRefusalOfARevokedSessionChangesNoCookie(String cookie) throws Exception {
        var cookies = lateAnswer(
                () -> {
                    changePassword(HASH);
                    if (cookie.equals("missing")) {
                        browser.cookies.remove("XSRF-TOKEN");
                    } else if (cookie.equals("other")) {
                        browser.cookies.put("XSRF-TOKEN", INVENTED);
                    }
                },
                browser::me,
                401);

        assertThat(cookies).isEmpty();
        assertUsable();
    }

    /**
     * No server can prevent this one: the session was fine when the answer was written. The browser then has the token of the
     * ended session, which is refused, and repairs itself.
     */
    @Test
    void lateTokenOfAReplacedSessionIsHarmless() throws Exception {
        var cookies = lateAnswer(() -> browser.cookies.remove("XSRF-TOKEN"), browser::me, 200);

        assertThat(cookies).containsExactly("XSRF-TOKEN=ID; Path=/; Secure; SameSite=Lax");
        assertCsrfError(browser.send(HttpMethod.POST, LOGOUT, null));
        assertThat(sessions()).isEqualTo(1);
        assertUsable();
    }

    /** Known limit: logout removes the cookies by contract, so the client must wait for it before the next login (M2-08). */
    @Test
    void lateLogoutRemovesTheCookieButNotTheNewSession() throws Exception {
        var cookies = lateAnswer(() -> {}, browser::logout, 204);

        assertThat(cookies).anyMatch(it -> it.startsWith(DELETED));
        assertThat(browser.session() == null).isTrue();
        assertThat(sessions()).isEqualTo(1);
    }

    @Test
    void endedSessionIsRefusedWithoutTouchingItsCookie() {
        logIn(browser);
        setStatus("LOCKED");

        var refused = browser.me();

        assertRefused(refused, 401, "UNAUTHENTICATED");
        assertThat(cookiesOf(refused)).isEmpty();
        assertThat(sessions()).isZero();
        // The dead cookie does no harm: the browser is a guest from now on, and can log in.
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        setStatus("ACTIVE");
        logIn(browser);
    }

    // Help

    private void logIn(Browser browser) {
        assertLoggedIn(browser.login(EMAIL, PASSWORD));
        assertLoggedIn(browser.me());
    }

    private static void assertCsrfError(Answer answer) {
        assertRefused(answer, 403, "CSRF_TOKEN_INVALID");
    }

    private void assertUsable() {
        assertLoggedIn(browser.me());
        assertThat(browser.logout().status()).isEqualTo(204);
        assertThat(sessions()).isZero();
    }

    private Answer change(String path, String json, String session, String cookie, String header) {
        return send(path, json, JSON, session, cookie, header);
    }

    /** Exactly these values; null leaves one out. */
    private Answer send(String path, String body, String type, String session, String cookie, String header) {
        var headers = new ArrayList<String>();
        var cookies = Stream.of(
                        session == null ? null : "__Host-CUN_SESSION=" + session,
                        cookie == null ? null : "XSRF-TOKEN=" + cookie)
                .filter(it -> it != null)
                .toList();
        if (!cookies.isEmpty()) {
            headers.addAll(List.of("Cookie", String.join("; ", cookies)));
        }
        if (header != null) {
            headers.addAll(List.of("X-XSRF-TOKEN", header));
        }
        if (body != null) {
            headers.addAll(List.of("Content-Type", type));
        }
        return new ApiClient(port).send(HttpMethod.POST, path, body, headers.toArray(String[]::new));
    }

    /** The masked form is a mask, here of zeros, and the token under this mask. */
    private static String parameter(String token, boolean masked) {
        var bytes = token.getBytes(StandardCharsets.UTF_8);
        var both = new byte[bytes.length * 2];
        System.arraycopy(bytes, 0, both, bytes.length, bytes.length);
        var value = masked ? Base64.getUrlEncoder().encodeToString(both) : token;
        return "_csrf=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /**
     * A request of this browser stops after it has read its session and account. The browser logs in again; then the answer
     * arrives and changes the cookies. Returns its cookies.
     */
    private List<String> lateAnswer(Runnable before, Supplier<Answer> request, int status) throws Exception {
        logIn(browser);
        var first = browser.session();
        before.run();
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
        var late = CompletableFuture.supplyAsync(request);
        assertThat(running.await(20, TimeUnit.SECONDS)).isTrue();

        // As another tab: the token of the first session, which this one may have lost.
        browser.cookies.put("XSRF-TOKEN", (String) sessionValue("csrfToken"));
        assertLoggedIn(browser.login(EMAIL, PASSWORD));
        var second = browser.session();
        assertLoggedIn(browser.me());
        release.countDown();
        var answer = late.get(20, TimeUnit.SECONDS);

        assertThat(answer.status()).isEqualTo(status);
        assertDifferent(first, second);
        var api = new ApiClient(port);
        assertThat(api.get(ME, "Cookie", "__Host-CUN_SESSION=" + first).status())
                .isEqualTo(401);
        assertThat(api.get(ME, "Cookie", "__Host-CUN_SESSION=" + second).status())
                .isEqualTo(200);
        return cookiesOf(answer);
    }
}
