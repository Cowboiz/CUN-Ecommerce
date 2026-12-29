package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.json.JsonMapper;

/** The display name, and who may call the endpoints below /me at all (ID-07, ID-09). */
@Tag("database")
class ProfileTests extends PasswordResetTestBase {

    private static final String ME = "/api/v1/me";

    @Test
    void nameIsStoredInItsNormalFormAndEndsNoSession() {
        var other = new Browser(port);
        other.login(EMAIL, PASSWORD);
        browser.login(EMAIL, PASSWORD);
        var session = browser.session();

        var answer = rename("\u00a0 Nguyễn  Văn An \t");

        assertLoggedIn(answer);
        assertThat(answer.json())
                .containsEntry("displayName", "Nguyễn  Văn An")
                .containsEntry("email", EMAIL)
                .containsEntry("roles", List.of("CUSTOMER"));
        assertThat(cookiesOf(answer)).isEmpty();
        assertThat(browser.me().json()).isEqualTo(answer.json());
        assertThat(other.me().json()).isEqualTo(answer.json());
        assertThat(browser.session().equals(session)).isTrue();
        assertThat(version()).isZero();
        assertThat(entries()).isEmpty();
    }

    /** Values that the client may not choose, with the right types, so nothing else could refuse them. */
    @Test
    void otherFieldsHaveNoEffect() {
        browser.login(EMAIL, PASSWORD);
        var before = account();

        var answer = send(
                browser,
                HttpMethod.PATCH,
                ME,
                Map.of(
                        "displayName", "Bình",
                        "id", "0193f0a1-0000-7000-8000-000000000001",
                        "email", "other@example.test",
                        "password", NEW_PASSWORD,
                        "passwordHash", "{bcrypt}other",
                        "status", "LOCKED",
                        "role", "ADMIN",
                        "roles", List.of("ADMIN"),
                        "securityVersion", 9,
                        "security_version", 9));

        assertLoggedIn(answer);
        before.put("display_name", "Bình");
        assertThat(account()).isEqualTo(before);
        assertThat(sql.queryForList("SELECT role FROM user_role", String.class)).containsExactly("CUSTOMER");
        assertLoggedIn(browser.me());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "{}|VALIDATION_FAILED",
                "{\"displayName\":null}|VALIDATION_FAILED",
                "{\"displayName\":\" \"}|VALIDATION_FAILED",
                "{\"displayName\":\"a\\nb\"}|VALIDATION_FAILED",
                "{\"displayName\":\"\\ud800\"}|VALIDATION_FAILED",
                "{\"displayName\":5}|MALFORMED_REQUEST",
                "{\"displayName\":[\"An\"]}|MALFORMED_REQUEST",
                "{\"displayName\":true}|MALFORMED_REQUEST",
                "[]|MALFORMED_REQUEST"
            })
    void wrongValuesChangeNothing(String body, String code) {
        browser.login(EMAIL, PASSWORD);
        browser.me();
        var before = account();

        assertRefused(browser.send(HttpMethod.PATCH, ME, body), 400, code);
        assertRefused(rename("ế".repeat(101)), 400, "VALIDATION_FAILED");
        assertThat(account()).isEqualTo(before);
        assertThat(rename("ế".repeat(100)).status()).isEqualTo(200);
    }

    /** Every endpoint below /me, each with a body that would work. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "PATCH /api/v1/me",
                "PUT /api/v1/me/password",
                "GET /api/v1/me/addresses",
                "POST /api/v1/me/addresses",
                "PUT /api/v1/me/addresses/ID",
                "DELETE /api/v1/me/addresses/ID"
            })
    void needsALoginAndTheTokenOfItsSession(String endpoint) {
        browser.login(EMAIL, PASSWORD);
        var id = (String) send(browser, HttpMethod.POST, ME + "/addresses", AddressTests.address("An"))
                .json()
                .get("id");
        var method = HttpMethod.valueOf(endpoint.split(" ")[0]);
        var path = endpoint.split(" ")[1].replace("ID", id);
        var body = method == HttpMethod.GET || method == HttpMethod.DELETE
                ? null
                : path.endsWith("password")
                        ? Map.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD)
                        : path.endsWith("me") ? Map.of("displayName", "Bình") : AddressTests.address("Bình");
        var before = List.of(account(), addresses());
        var guest = new Browser(port);

        assertRefused(send(guest, method, path, body), 401, "UNAUTHENTICATED");
        if (method != HttpMethod.GET) {
            var other = new Browser(port);
            other.login(EMAIL, PASSWORD);
            other.me();
            for (var token : new String[] {null, guest.token(), other.token()}) {
                var copy = new Browser(port);
                copy.cookies.putAll(browser.cookies);
                copy.cookies.remove("XSRF-TOKEN");
                if (token != null) {
                    copy.cookies.put("XSRF-TOKEN", token);
                }
                var text = body == null ? null : JsonMapper.shared().writeValueAsString(body);
                assertRefused(copy.send(method, path, text), 403, "CSRF_TOKEN_INVALID");
            }
        }
        assertThat(List.of(account(), addresses())).isEqualTo(before);
        // Not vacuous: with everything it works.
        assertThat(send(browser, method, path, body).status()).isBetween(200, 204);
    }

    /** No wildcard: the neighbours are closed. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/me", "/api/v1/me/password", "/api/v1/me/roles", "/api/v1/me/addresses/1/2"})
    void nothingElseBelowMeIsOpen(String path) {
        browser.login(EMAIL, PASSWORD);

        var answer = new ApiClient(port).get(path, "Cookie", "__Host-CUN_SESSION=" + browser.session());

        assertRefused(answer, 403, "ACCESS_DENIED");
    }

    private Answer rename(String name) {
        return send(browser, HttpMethod.PATCH, ME, Map.of("displayName", name));
    }

    private Map<String, Object> account() {
        return sql.queryForMap(
                "SELECT id, email, password_hash, display_name, status, security_version, created_at FROM user_account");
    }

    private List<Map<String, Object>> addresses() {
        return sql.queryForList("SELECT * FROM address");
    }
}
