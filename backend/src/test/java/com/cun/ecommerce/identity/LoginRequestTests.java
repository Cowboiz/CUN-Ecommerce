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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.core.json.JsonWriteFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * What a login refuses before it counts or calculates. Without a database, an accepted request ends with 500: nobody can guess
 * uncounted while the counter is unreachable.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("nodb")
class LoginRequestTests {

    private static final String PATH = "/api/v1/auth/login";
    private static final String PASSWORD = "violet-kettle-on-a-boat";
    /** Half characters arrive only in this form. */
    private static final JsonMapper JSON =
            JsonMapper.builder().enable(JsonWriteFeature.ESCAPE_NON_ASCII).build();

    private static final int LIMIT = 64 * 1024;

    @LocalServerPort
    int port;

    ApiClient api;

    @BeforeEach
    void connect() {
        api = new ApiClient(port);
    }

    static Stream<Arguments> invalidValues() {
        return Stream.of(
                Arguments.of("email", null, "is required"),
                Arguments.of("email", "an.example.test", "must be an email address"),
                Arguments.of("email", "an\u0000@example.test", "must be an email address"),
                Arguments.of("email", "\u212Aim@example.test", "must be an email address"),
                Arguments.of("email", "a".repeat(242) + "@example.test", "must have 3 to 254 characters"),
                Arguments.of("password", null, "is required"),
                Arguments.of("password", "", "is required"),
                Arguments.of("password", "a".repeat(73), "is too long"),
                Arguments.of("password", "ế".repeat(24) + "x", "is too long"),
                Arguments.of("password", "e\u0302\u0301".repeat(25), "is too long"),
                Arguments.of("password", "violet-kettle-\uD83D", "contains invalid characters"));
    }

    @ParameterizedTest
    @MethodSource
    void invalidValues(String field, String value, String message) {
        var answer = login(field, value);

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.json())
                .containsEntry("code", "VALIDATION_FAILED")
                .containsEntry("errors", List.of(Map.of("field", field, "message", message)));
        if (value != null && value.length() > 3) {
            assertThat(answer.body()).doesNotContain(value);
        }
    }

    /** No rule for new passwords: an old one can be short or common. 72 bytes fit, also when they arrive as more. */
    @ParameterizedTest
    @ValueSource(strings = {"x", " ", "password", "an@example.test"})
    void anyPasswordCanBeTried(String password) {
        assertAccepted(login("password", password));
    }

    @Test
    void longestPasswordsCanBeTried() {
        assertAccepted(login("password", "a".repeat(72)));
        assertAccepted(login("password", "ế".repeat(24)));
        assertAccepted(login("password", "e\u0302\u0301".repeat(24)));
    }

    static Stream<Arguments> otherTypes() {
        return Stream.of("email", "password")
                .flatMap(field -> Stream.of("123456789012345678", "1.5", "true", "[]", "[\"" + PASSWORD + "\"]", "{}")
                        .map(value -> Arguments.of(field, value)));
    }

    @ParameterizedTest
    @MethodSource
    void otherTypes(String field, String value) {
        var fields = valid();
        fields.put(field, "@@");

        var answer = post(JSON.writeValueAsString(fields).replace("\"@@\"", value));

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.json()).containsEntry("code", "MALFORMED_REQUEST");
        assertThat(answer.body()).doesNotContain(PASSWORD, "123456789012345");
    }

    @Test
    void bodyHasTheSameLimitAsEverywhere() {
        var body = JSON.writeValueAsString(valid());

        assertAccepted(post(body + " ".repeat(LIMIT - body.length())));
        var answer = post(body + " ".repeat(LIMIT - body.length() + 1));
        assertThat(answer.status()).isEqualTo(413);
        assertThat(answer.json()).containsEntry("code", "CONTENT_TOO_LARGE").containsEntry("instance", PATH);
    }

    @Test
    void otherFormatsAreRefused() {
        var form = check(api.post(PATH, "email=a", "Content-Type", "application/x-www-form-urlencoded"));
        assertThat(form.status()).isEqualTo(415);
        var xml = check(api.post(
                PATH, JSON.writeValueAsString(valid()), "Content-Type", "application/json", "Accept", "text/xml"));
        assertThat(xml.status()).isEqualTo(406);
    }

    @Test
    void csrfTokenIsNeededForLoginAndLogout() {
        for (var path : List.of(PATH, "/api/v1/auth/logout")) {
            for (var headers : List.of(
                    new String[] {},
                    new String[] {"Cookie", "XSRF-TOKEN=one"},
                    new String[] {"X-XSRF-TOKEN", "one"},
                    new String[] {"Cookie", "XSRF-TOKEN=one", "X-XSRF-TOKEN", "two"})) {
                var answer = api.send(HttpMethod.POST, path, null, headers);
                assertThat(answer.status()).isEqualTo(403);
                assertThat(answer.json()).containsEntry("code", "CSRF_TOKEN_INVALID");
            }
        }
    }

    @Test
    void onlyTheDescribedMethodsAreOpen() {
        for (var path : List.of(PATH, "/api/v1/auth/logout")) {
            assertThat(api.get(path).status()).as(path).isEqualTo(401);
        }
        for (var path : List.of(
                PATH + "/",
                PATH + "/x",
                "/api/v1/auth/Login",
                "/api/v1/auth/logout/x",
                "/api/v1/auth/password-resets/x",
                "/login",
                "/logout")) {
            assertThat(api.post(path, "{}", "Content-Type", "application/json").status())
                    .as(path)
                    .isEqualTo(401);
        }
        assertThat(api.post("/api/v1/auth/me", null).status()).isEqualTo(401);
    }

    private static Map<String, Object> valid() {
        return new HashMap<>(Map.of("email", "an@example.test", "password", PASSWORD));
    }

    private Answer login(String field, String value) {
        var fields = valid();
        fields.put(field, value);
        return post(JSON.writeValueAsString(fields));
    }

    private Answer post(String body) {
        return check(api.post(PATH, body, "Content-Type", "application/json"));
    }

    private static Answer check(Answer answer) {
        return OpenApiContract.check(HttpMethod.POST, PATH, answer);
    }

    private static void assertAccepted(Answer answer) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(500);
        assertThat(answer.json()).containsEntry("code", "INTERNAL_ERROR");
    }
}
