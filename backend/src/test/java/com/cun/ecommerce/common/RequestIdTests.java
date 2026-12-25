package com.cun.ecommerce.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.cun.fixture.ApiClient;
import com.cun.fixture.ErrorEndpoints;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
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
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("nodb")
@Import(ErrorEndpoints.class)
@ExtendWith(OutputCaptureExtension.class)
class RequestIdTests {

    private static final String UUID = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";

    @LocalServerPort
    int port;

    ApiClient api;

    @BeforeEach
    void connect() {
        api = new ApiClient(port);
    }

    @Test
    void createsAnIdWhenTheClientSendsNone() {
        var first = api.get("/test/ok");
        var second = api.get("/test/ok");

        assertThat(first.requestId()).matches(UUID).isNotEqualTo(second.requestId());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "client-1",
                "01JFX2M7_abc-DEF",
                "a234567890123456789012345678901234567890123456789012345678901234"
            })
    void keepsAValidIdOfTheClient(String id) {
        assertThat(api.get("/test/ok", "X-Request-ID", id).requestId()).isEqualTo(id);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "short12",
                "a2345678901234567890123456789012345678901234567890123456789012345",
                "with space",
                "line%0Abreak",
                "<script>alert(1)</script>",
                "${jndi:ldap://example}",
                "tab\there-123"
            })
    void replacesAnUnsafeId(String id, CapturedOutput output) {
        var answer = api.get("/test/ok", "X-Request-ID", id);

        assertThat(answer.requestId()).matches(UUID);
        awaitCompletionLine(output, answer.requestId());
        assertThat(output).doesNotContain(id);
    }

    @Test
    void replacesTheIdWhenSeveralAreSent() {
        assertThat(api.get("/test/ok", "X-Request-ID", "client-1", "X-Request-ID", "client-2")
                        .requestId())
                .matches(UUID);
    }

    @Test
    void headerBodyAndLogHaveTheSameId(CapturedOutput output) {
        for (var answer : List.of(
                api.get("/api/v1/unknown"),
                api.send(HttpMethod.POST, "/api/v1/unknown", "{}"),
                api.get("/api/v1/a;b=c"),
                api.get("/test/nothing"),
                api.get("/test/failure"))) {
            assertThat(answer.json()).containsEntry("requestId", answer.requestId());
            assertThat(awaitCompletionLine(output, answer.requestId())).contains(" " + answer.status() + " ");
        }
    }

    @Test
    void healthKeepsItsBodyAndGetsTheHeader() {
        var health = api.get("/api/actuator/health");

        assertThat(health.body()).isEqualTo("{\"status\":\"UP\"}");
        assertThat(health.requestId()).matches(UUID);
    }

    @Test
    void parallelRequestsDoNotMixTheirIds() throws Exception {
        try (var threads = Executors.newFixedThreadPool(20)) {
            var answers = threads.invokeAll(IntStream.range(0, 300)
                    .<java.util.concurrent.Callable<Boolean>>mapToObj(i -> () -> {
                        var id = "parallel-" + i;
                        var answer = api.get("/test/ok", "X-Request-ID", id);
                        return id.equals(answer.requestId())
                                && id.equals(answer.json().get("requestId"));
                    })
                    .toList());
            for (var answer : answers) {
                assertThat(answer.get()).isTrue();
            }
        }
    }

    @Test
    void asyncRequestIsLoggedOnceWithItsResult(CapturedOutput output) {
        var answer = api.get("/test/async");
        var failure = api.get("/test/async-failure");

        assertThat(answer.body()).isEqualTo("[\"done\"]");
        assertThat(awaitCompletionLine(output, answer.requestId())).contains("GET /test/async 200 ");
        assertThat(awaitCompletionLine(output, failure.requestId())).contains("GET /test/async-failure 500 ");
    }

    /** Tomcat answers TRACE before any filter. Only the error page passes through them. */
    @Test
    void requestRejectedByTheContainerIsLoggedToo(CapturedOutput output) {
        var answer = api.send(HttpMethod.TRACE, "/test/ok", null);

        assertThat(answer.json()).containsEntry("requestId", answer.requestId());
        assertThat(awaitCompletionLine(output, answer.requestId())).contains("TRACE /test/ok 405 ");
    }

    @Test
    void logContainsNothingSecret(CapturedOutput output) {
        var secret = ErrorEndpoints.SECRET;
        var answer = api.post(
                "/test/form?token=" + secret,
                "{\"password\":\"" + secret + "\"}",
                "Content-Type",
                "application/json",
                "Authorization",
                "Bearer " + secret,
                "Cookie",
                "JSESSIONID=" + secret);
        var malformed = api.post("/test/form", "{\"password\":\"" + secret, "Content-Type", "application/json");
        var rejected = api.get("/test/ok;jsessionid=" + secret);

        assertThat(awaitCompletionLine(output, answer.requestId())).contains("POST /test/form 400 ");
        awaitCompletionLine(output, malformed.requestId());
        assertThat(awaitCompletionLine(output, rejected.requestId())).contains("GET /test/ok 400 ");
        assertThat(output).doesNotContain(secret, "test-token");
    }

    /** The line is written after the response is sent, so it can come a moment later. Fails if there is more than one. */
    private static String awaitCompletionLine(CapturedOutput output, String id) {
        await().until(() -> !completionLines(output, id).isEmpty());
        assertThat(completionLines(output, id)).hasSize(1);
        return completionLines(output, id).getFirst();
    }

    private static List<String> completionLines(CapturedOutput output, String id) {
        return output.getOut()
                .lines()
                .filter(line -> line.contains(id) && line.matches(".*(GET|POST|TRACE) /\\S* \\d{3} \\d+ ms.*"))
                .toList();
    }
}
