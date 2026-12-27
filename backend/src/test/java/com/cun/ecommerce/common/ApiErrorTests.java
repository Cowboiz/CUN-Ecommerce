package com.cun.ecommerce.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.ErrorEndpoints;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

/** The error format of docs/API_CONTRACT.md, through a real server. Compares whole bodies, so extra fields are noticed. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("nodb")
@Import(ErrorEndpoints.class)
@ExtendWith(OutputCaptureExtension.class)
class ApiErrorTests {

    private static final String JSON = "application/json";

    @LocalServerPort
    int port;

    ApiClient api;

    @BeforeEach
    void connect() {
        api = new ApiClient(port);
    }

    @Test
    void reportsEveryInvalidFieldWithoutItsValue() {
        var answer = api.post(
                "/test/form",
                "{\"name\":\" \",\"quantity\":0,\"password\":\"" + ErrorEndpoints.SECRET + "\"}",
                "Content-Type",
                JSON);

        assertInvalid(
                answer,
                "/test/form",
                Map.of("field", "name", "message", "must not be blank"),
                Map.of("field", "password", "message", "must contain only digits"),
                Map.of("field", "quantity", "message", "must be greater than or equal to 1"));
    }

    @Test
    void reportsAnInvalidObjectWithoutAField() {
        var answer =
                api.post("/test/form", "{\"name\":\"123\",\"quantity\":1,\"password\":\"123\"}", "Content-Type", JSON);

        assertInvalid(answer, "/test/form", Map.of("message", "name and password must differ"));
    }

    @Test
    void validationTextDoesNotDependOnTheLanguageOfTheBrowser() {
        var answer = api.get("/test/search?q=a&max-price=0", "Accept-Language", "de");

        assertInvalid(
                answer, "/test/search", Map.of("field", "max-price", "message", "must be greater than or equal to 1"));
    }

    @Test
    void reportsAMissingParameter() {
        assertInvalid(api.get("/test/search"), "/test/search", Map.of("field", "q", "message", "is required"));
    }

    @Test
    void reportsAWrongTypeWithoutTheValue() {
        assertInvalid(
                api.get("/test/items/not-a-uuid"),
                "/test/items/not-a-uuid",
                Map.of("field", "id", "message", "has the wrong format"));
        assertInvalid(
                api.get("/test/search?q=a&max-price=" + ErrorEndpoints.SECRET),
                "/test/search",
                Map.of("field", "max-price", "message", "has the wrong format"));
        // Spring's own text for this one names the value and the Java types.
        assertInvalid(
                api.get("/test/filter?size=" + ErrorEndpoints.SECRET),
                "/test/filter",
                Map.of("field", "size", "message", "has the wrong format"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"password\":\"" + ErrorEndpoints.SECRET, "", "{\"quantity\":\"many\"}", "[]"})
    void malformedJsonIsReportedWithoutTheContent(String body) {
        assertProblem(
                api.post("/test/form", body, "Content-Type", JSON),
                HttpStatus.BAD_REQUEST,
                "MALFORMED_REQUEST",
                "/test/form");
    }

    /** A mistake of the client, although Tomcat reports it with an exception that looks like one of ours. */
    @ParameterizedTest
    @ValueSource(strings = {"/test/search?q=%FF", "/test/filter?size=%FF"})
    void parameterWithBrokenEncodingIsMalformed(String uri) {
        assertProblem(api.get(uri), HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", uri.replaceAll("\\?.*", ""));
    }

    /** A filter that reads parameters fails before any controller. */
    @Test
    void parameterWithBrokenEncodingIsMalformedForFiltersToo(CapturedOutput output) {
        assertProblem(
                api.get("/test/ok?token=" + ErrorEndpoints.SECRET + "%FF", ErrorEndpoints.FAIL_HEADER, "parameters"),
                HttpStatus.BAD_REQUEST,
                "MALFORMED_REQUEST",
                "/test/ok");
        assertThat(output).doesNotContain(ErrorEndpoints.SECRET, "InvalidParameterException");
    }

    /** The CSRF filter looks only at the header, so it refuses this request without reading the address. */
    @Test
    void csrfFilterReadsNoParameters(CapturedOutput output) {
        assertProblem(
                api.send(HttpMethod.POST, "/api/v1/unknown?_csrf=" + ErrorEndpoints.SECRET + "%FF", null),
                HttpStatus.FORBIDDEN,
                "CSRF_TOKEN_INVALID",
                "/api/v1/unknown");
        assertThat(output).doesNotContain(ErrorEndpoints.SECRET);
    }

    @Test
    void unsupportedMethodNamesTheSupportedOnes() {
        var answer = api.post("/test/ok", "{}", "Content-Type", JSON);

        assertProblem(answer, HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "/test/ok");
        assertThat(answer.headers().getAllow()).contains(HttpMethod.GET);
    }

    @Test
    void unsupportedRequestFormat() {
        assertProblem(
                api.post("/test/form", "<form/>", "Content-Type", "application/xml"),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "UNSUPPORTED_MEDIA_TYPE",
                "/test/form");
    }

    @Test
    void responseFormatThatIsNotAvailable() {
        assertProblem(
                api.get("/test/ok", "Accept", "text/csv"), HttpStatus.NOT_ACCEPTABLE, "NOT_ACCEPTABLE", "/test/ok");
    }

    /** A browser asks for HTML. The answer keeps the one format of the API. */
    @ParameterizedTest
    @ValueSource(strings = {"text/html", "application/xml", "image/png"})
    void errorIgnoresAnAcceptHeaderThatDoesNotFit(String accept) {
        assertProblem(
                api.get("/test/failure", "Accept", accept),
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "/test/failure");
        assertProblem(
                api.get("/api/v1/unknown", "Accept", accept),
                HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED",
                "/api/v1/unknown");
    }

    @Test
    void unknownAddressIsNotFoundOnlyWhereAccessIsAllowed() {
        assertProblem(api.get("/test/nothing"), HttpStatus.NOT_FOUND, "NOT_FOUND", "/test/nothing");
        assertProblem(api.get("/nothing"), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "/nothing");
    }

    @Test
    void unexpectedErrorIsLoggedOnceAndHiddenFromTheClient(CapturedOutput output) {
        var answer = api.get("/test/failure");

        assertProblem(answer, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "/test/failure");
        assertThat(output.getOut().split("java.lang.IllegalStateException", -1)).hasSize(2);
        assertThat(output.getOut().lines().filter(line -> line.contains("Request failed")))
                .singleElement()
                .asString()
                .contains(answer.requestId());
    }

    @Test
    void errorInAFilterHasTheSameFormatAndIsLoggedOnce(CapturedOutput output) {
        var answer = api.get("/test/ok?token=" + ErrorEndpoints.SECRET, ErrorEndpoints.FAIL_HEADER, "yes");

        assertProblem(answer, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "/test/ok");
        assertThat(output.getOut().split("java.lang.IllegalStateException", -1)).hasSize(2);
        assertThat(output.getOut().lines().filter(line -> line.contains("Request failed outside a controller")))
                .singleElement()
                .asString()
                .contains(answer.requestId());
    }

    @Test
    void urlRejectedByTheFirewallHasTheSameFormat() {
        // The part after the semicolon could be a session ID.
        assertProblem(
                api.get("/api/v1/a;jsessionid=" + ErrorEndpoints.SECRET),
                HttpStatus.BAD_REQUEST,
                "MALFORMED_REQUEST",
                "/api/v1/a");
        assertProblem(api.get("/api//v1"), HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "/api/v1");
    }

    /** Known only by its status. The reason is written for developers, so it is not shown. */
    @Test
    void otherStatusGetsAStandardCode() {
        var answer = api.get("/test/conflict");

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.json()).containsEntry("code", "CONFLICT").containsEntry("title", "Conflict");
        assertThat(answer.body()).doesNotContain(ErrorEndpoints.SECRET);
    }

    @Test
    void loggedInUserWithoutTheRoleIsForbidden() {
        assertProblem(api.get("/test/admin"), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "/test/admin");
        assertProblem(
                api.get("/test/admin", ErrorEndpoints.USER_HEADER, "yes"),
                HttpStatus.FORBIDDEN,
                "ACCESS_DENIED",
                "/test/admin");
    }

    /** The handler for unexpected errors must not turn this into 500. */
    @Test
    void denialInsideAControllerIsLeftToSpringSecurity() {
        assertProblem(api.get("/test/denied"), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "/test/denied");
        assertProblem(
                api.get("/test/denied", ErrorEndpoints.USER_HEADER, "yes"),
                HttpStatus.FORBIDDEN,
                "ACCESS_DENIED",
                "/test/denied");
    }

    @Test
    void changeWithoutCsrfTokenHasItsOwnCode() {
        assertProblem(
                api.send(HttpMethod.POST, "/test/form", "{}", "Content-Type", JSON),
                HttpStatus.FORBIDDEN,
                "CSRF_TOKEN_INVALID",
                "/test/form");
    }

    @Test
    void asyncErrorHasTheSameFormat() {
        assertProblem(
                api.get("/test/async-failure"),
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "/test/async-failure");
    }

    @SafeVarargs
    private static void assertInvalid(Answer answer, String path, Map<String, String>... errors) {
        assertBody(answer, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", path, List.of(errors));
    }

    private static void assertProblem(Answer answer, HttpStatus status, String code, String path) {
        assertBody(answer, status, code, path, null);
    }

    private static void assertBody(Answer answer, HttpStatus status, String code, String path, Object errors) {
        var expected = new HashMap<String, Object>(Map.of(
                "type", "about:blank",
                "title", status.getReasonPhrase(),
                "status", status.value(),
                "detail", ErrorCode.valueOf(code).detail(),
                "instance", path,
                "code", code,
                "requestId", String.valueOf(answer.requestId())));
        if (errors != null) {
            expected.put("errors", errors);
        }
        assertThat(answer.json()).isEqualTo(expected);
        assertThat(answer.status()).isEqualTo(status.value());
        assertThat(answer.requestId()).isNotBlank();
        assertThat(answer.headers().getFirst(HttpHeaders.CONTENT_TYPE)).isEqualTo("application/problem+json");
        assertThat(answer.body()).doesNotContain(ErrorEndpoints.SECRET, "Exception", "SELECT", "java.", "com.cun");
        assertThat(String.valueOf(answer.headers().get(HttpHeaders.SET_COOKIE))).doesNotContain("JSESSIONID");
    }
}
