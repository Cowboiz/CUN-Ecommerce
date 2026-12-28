package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.OpenApiContract;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

/** What both endpoints refuse before they need the database. Without one, a request that gets further ends with 500. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("nodb")
class PasswordResetRequestTests {

    private static final String REQUEST = "/api/v1/auth/password-reset-requests";
    private static final String RESET = "/api/v1/auth/password-resets";
    private static final String TOKEN = "A".repeat(43);

    @LocalServerPort
    int port;

    ApiClient api;

    @BeforeEach
    void connect() {
        api = new ApiClient(port);
    }

    static Stream<Arguments> invalidValues() {
        return Stream.of(
                Arguments.of(REQUEST, "email", null, "is required"),
                Arguments.of(REQUEST, "email", "an.example.test", "must be an email address"),
                Arguments.of(REQUEST, "email", "an@example.test\nBcc: b@example.test", "must be an email address"),
                Arguments.of(REQUEST, "email", "a".repeat(242) + "@example.test", "must have 3 to 254 characters"),
                Arguments.of(RESET, "token", null, "is required"),
                Arguments.of(RESET, "newPassword", null, "is required"));
    }

    @ParameterizedTest
    @MethodSource
    void invalidValues(String path, String field, String value, String message) {
        var answer = post(path, field, value);

        assertRefused(answer, 400, "VALIDATION_FAILED");
        assertThat(answer.json()).containsEntry("errors", List.of(Map.of("field", field, "message", message)));
        if (value != null) {
            assertThat(answer.body()).doesNotContain("example.test");
        }
    }

    /** One code for everything that is wrong with a link, also for its form. */
    @ParameterizedTest
    @ValueSource(strings = {"", "x", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "' OR 1=1 --"})
    void textThatIsNoTokenIsAnInvalidLink(String token) {
        assertRefused(post(RESET, "token", token), 400, "RESET_LINK_INVALID");
    }

    /** The counter and the link are in the database. Nothing happens uncounted or unchecked. */
    @ParameterizedTest
    @ValueSource(strings = {REQUEST, RESET})
    void withoutADatabaseNothingIsAccepted(String path) {
        assertRefused(post(path, "note", "ignored"), 500, "INTERNAL_ERROR");
    }

    @ParameterizedTest
    @ValueSource(strings = {REQUEST, RESET})
    void bothNeedACsrfTokenAndOnlyPost(String path) {
        var body = body(path, "note", "ignored");
        var json = new String[] {"Content-Type", "application/json"};

        assertRefused(api.send(HttpMethod.POST, path, body, json), 403, "CSRF_TOKEN_INVALID");
        assertRefused(
                api.send(
                        HttpMethod.POST,
                        path + "?_csrf=t",
                        body,
                        "Content-Type",
                        "application/json",
                        "Cookie",
                        "XSRF-TOKEN=t"),
                403,
                "CSRF_TOKEN_INVALID");
        assertRefused(api.get(path), 401, "UNAUTHENTICATED");
    }

    @ParameterizedTest
    @ValueSource(strings = {REQUEST, RESET})
    void otherBodiesAreRefused(String path) {
        var json = new String[] {"Content-Type", "application/json"};

        assertRefused(
                api.post(path, "email=an@example.test", "Content-Type", "text/plain"), 415, "UNSUPPORTED_MEDIA_TYPE");
        assertRefused(api.post(path, "{", json), 400, "MALFORMED_REQUEST");
        assertRefused(api.post(path, body(path, "note", "x".repeat(64 * 1024)), json), 413, "CONTENT_TOO_LARGE");
        // A number is no text.
        assertRefused(
                api.post(path, "{\"email\":1,\"token\":1,\"newPassword\":123456789012345678}", json),
                400,
                "MALFORMED_REQUEST");
    }

    private Answer post(String path, String field, String value) {
        var answer = api.post(path, body(path, field, value), "Content-Type", "application/json");
        return OpenApiContract.check(HttpMethod.POST, path, answer);
    }

    private static String body(String path, String field, String value) {
        var body = new HashMap<String, Object>(
                path.equals(REQUEST)
                        ? Map.of("email", "an@example.test")
                        : Map.of("token", TOKEN, "newPassword", "violet-kettle-on-a-boat"));
        body.put(field, value);
        return JsonMapper.shared().writeValueAsString(body);
    }

    private static void assertRefused(Answer answer, int status, String code) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(status);
        assertThat(answer.json()).containsEntry("code", code).containsEntry("requestId", answer.requestId());
    }
}
