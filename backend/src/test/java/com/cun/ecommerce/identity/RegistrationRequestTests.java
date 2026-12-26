package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.OpenApiContract;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.core.json.JsonWriteFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * What is refused before anything expensive happens. Without a database, an accepted request ends with 500: that is also the
 * proof that nobody registers uncounted while the counter is unreachable.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("nodb")
class RegistrationRequestTests {

    private static final String PATH = "/api/v1/auth/register";
    private static final String PASSWORD = "violet-kettle-on-a-boat";
    private static final String EMAIL_ERROR = "must be an email address";
    private static final String NAME_ERROR = "must have 1 to 100 characters and no control characters";

    /** Half characters arrive only in this form. Written as UTF-8, they would already be a "?". */
    private static final JsonMapper JSON =
            JsonMapper.builder().enable(JsonWriteFeature.ESCAPE_NON_ASCII).build();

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
                Arguments.of("email", "an.example.test", EMAIL_ERROR),
                Arguments.of("email", "@example.test", EMAIL_ERROR),
                Arguments.of("email", "an@", EMAIL_ERROR),
                Arguments.of("email", "an@b@example.test", EMAIL_ERROR),
                Arguments.of("email", "a n@example.test", EMAIL_ERROR),
                Arguments.of("email", "an@example.test\nBcc: other@example.test", EMAIL_ERROR),
                Arguments.of("email", "ân@example.test", EMAIL_ERROR),
                // Java's lower case of the Kelvin sign is an ordinary "k".
                Arguments.of("email", "\u212Aim@example.test", EMAIL_ERROR),
                Arguments.of("email", "a".repeat(242) + "@example.test", "must have 3 to 254 characters"),
                Arguments.of("displayName", null, "is required"),
                Arguments.of("displayName", "", NAME_ERROR),
                Arguments.of("displayName", " \u00A0\u3000\t", NAME_ERROR),
                Arguments.of("displayName", "a".repeat(101), NAME_ERROR),
                Arguments.of("displayName", "An\u0000", NAME_ERROR),
                Arguments.of("displayName", "An\nBình", NAME_ERROR),
                Arguments.of("displayName", "An\uD83D", NAME_ERROR),
                Arguments.of("password", null, "is required"),
                Arguments.of("password", "", "must have at least 15 characters"),
                Arguments.of("password", "violet-kettle1", "must have at least 15 characters"),
                Arguments.of("password", "violet-kettle-".repeat(6), "is too long"),
                Arguments.of("password", "violet-kettle-\uD83D", "contains invalid characters"),
                Arguments.of("password", "PasswordPassword", "is too easy to guess"));
    }

    @ParameterizedTest
    @MethodSource
    void invalidValues(String field, String value, String message) {
        var answer = register(field, value);

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.json())
                .containsEntry("code", "VALIDATION_FAILED")
                .containsEntry("errors", List.of(Map.of("field", field, "message", message)));
        if (value != null && value.length() > 3) {
            assertThat(answer.body()).doesNotContain(value.strip());
        }
    }

    static Stream<Arguments> validValues() {
        return Stream.of(
                Arguments.of("email", "a@b"),
                Arguments.of("email", "  An.Nguyen+shop@Example.TEST "),
                Arguments.of("email", "a".repeat(241) + "@example.test"),
                Arguments.of("displayName", "Ẩn Nguyễn"),
                Arguments.of("displayName", "  " + "ế".repeat(100) + "\u00A0"),
                Arguments.of("displayName", "😀".repeat(100)),
                Arguments.of("password", "violet kettle  "));
    }

    /** Passes every check and then stops at the counter, before any password calculation. */
    @ParameterizedTest
    @MethodSource
    void validValues(String field, String value) {
        var answer = register(field, value);

        assertThat(answer.status()).isEqualTo(500);
        assertThat(answer.json()).containsEntry("code", "INTERNAL_ERROR").doesNotContainKey("errors");
    }

    @Test
    void passwordMustNotBeTheEmailAddress() {
        var answer = send(
                Map.of("email", "An.Nguyen@example.test", "password", "an.nguyen@EXAMPLE.test", "displayName", "An"));

        assertThat(answer.json())
                .containsEntry("errors", List.of(Map.of("field", "password", "message", "is too easy to guess")));
    }

    @Test
    void allErrorsComeTogether() {
        var answer = send(Map.of("email", "an.example.test", "password", "secret-value"));

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.json())
                .containsEntry(
                        "errors",
                        List.of(
                                Map.of("field", "displayName", "message", "is required"),
                                Map.of("field", "email", "message", EMAIL_ERROR),
                                Map.of("field", "password", "message", "must have at least 15 characters")));
        assertThat(answer.body()).doesNotContain("secret-value");
    }

    @Test
    void unreadableBodyIsNotQuoted() {
        for (var body : List.of(
                "{\"password\": \"secret-value", "secret-value", "", "[]", "{\"password\": [\"secret-value\"]}")) {
            var answer = check(api.post(PATH, body, "Content-Type", "application/json"));
            assertThat(answer.status()).as(body).isEqualTo(400);
            assertThat(answer.json()).containsEntry("code", "MALFORMED_REQUEST");
            assertThat(answer.body()).doesNotContain("secret-value");
        }
    }

    @Test
    void otherFormatsAreRefused() {
        var body = JSON.writeValueAsString(valid());

        assertThat(check(api.post(PATH, body, "Content-Type", "text/plain")).status())
                .isEqualTo(415);
        assertThat(check(api.post(PATH, body, "Content-Type", "application/json", "Accept", "text/html"))
                        .status())
                .isEqualTo(406);
    }

    /** Once with the length in advance, once in chunks, where it is unknown until the end. */
    @Test
    void largeBodyIsRefused() throws Exception {
        var fields = valid();
        fields.put("note", "x".repeat(65 * 1024));
        var body = JSON.writeValueAsString(fields);

        var answer = send(fields);
        var chunked = HttpClient.newHttpClient()
                .send(
                        HttpRequest.newBuilder(URI.create("http://localhost:" + port + PATH))
                                .headers(
                                        "Content-Type",
                                        "application/json",
                                        "Cookie",
                                        "XSRF-TOKEN=t",
                                        "X-XSRF-TOKEN",
                                        "t")
                                .POST(HttpRequest.BodyPublishers.ofInputStream(
                                        () -> new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8))))
                                .build(),
                        HttpResponse.BodyHandlers.ofString());

        assertThat(answer.status()).isEqualTo(413);
        assertThat(answer.json()).containsEntry("code", "CONTENT_TOO_LARGE");
        assertThat(chunked.statusCode()).isEqualTo(413);
        assertThat(chunked.body()).contains("\"code\":\"CONTENT_TOO_LARGE\"");
        // Just below the limit it is read, and the unknown field is ignored.
        fields.put("note", "x".repeat(63 * 1024));
        assertThat(send(fields).status()).isEqualTo(500);
    }

    @Test
    void csrfTokenIsNeededAlthoughTheAddressIsPublic() {
        var body = JSON.writeValueAsString(valid());
        var json = new String[] {"Content-Type", "application/json"};

        for (var headers : List.of(
                new String[] {},
                new String[] {"Cookie", "XSRF-TOKEN=one"},
                new String[] {"X-XSRF-TOKEN", "one"},
                new String[] {"Cookie", "XSRF-TOKEN=one", "X-XSRF-TOKEN", "two"})) {
            var all = Stream.concat(Stream.of(json), Stream.of(headers)).toArray(String[]::new);
            var answer = check(api.send(HttpMethod.POST, PATH, body, all));
            assertThat(answer.status()).isEqualTo(403);
            assertThat(answer.json()).containsEntry("code", "CSRF_TOKEN_INVALID");
        }
    }

    /** Neither another method nor a similar address is open. */
    @Test
    void onlyExactlyThisEndpointIsPublic() {
        assertThat(api.get(PATH).status()).isEqualTo(401);
        for (var method : List.of(HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE)) {
            assertThat(api.send(method, PATH, null, "Cookie", "XSRF-TOKEN=t", "X-XSRF-TOKEN", "t")
                            .status())
                    .isEqualTo(401);
        }
        for (var path :
                List.of(PATH + "/", PATH + "/x", "/api/v1/auth", "/api/v1/auth/Register", "/api/v1/auth/login")) {
            assertThat(api.post(path, "{}", "Content-Type", "application/json").status())
                    .as(path)
                    .isEqualTo(401);
        }
        // The generator of the document is on the test classpath only, and denied even there.
        assertThat(api.get("/v3/api-docs").status()).isEqualTo(401);
        assertThat(api.get("/swagger-ui/index.html").status()).isEqualTo(401);
    }

    private static Map<String, Object> valid() {
        return new HashMap<>(Map.of("email", "an@example.test", "password", PASSWORD, "displayName", "An"));
    }

    private Answer register(String field, String value) {
        var fields = valid();
        fields.put(field, value);
        return send(fields);
    }

    private Answer send(Map<String, Object> fields) {
        return check(api.post(PATH, JSON.writeValueAsString(fields), "Content-Type", "application/json"));
    }

    private static Answer check(Answer answer) {
        return OpenApiContract.check(HttpMethod.POST, PATH, answer);
    }
}
