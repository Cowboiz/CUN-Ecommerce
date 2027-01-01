package com.cun.ecommerce.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cun.fixture.ApiClient;
import com.cun.fixture.ErrorEndpoints;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** The log of an unexpected error: enough to find the cause, without any text from the exception. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("nodb")
@Import(ErrorEndpoints.class)
@ExtendWith(OutputCaptureExtension.class)
class ExceptionLogTests {

    private static final String ID = "exception-log";
    private static final String END_OF_CHUNKS = "\r\n0\r\n\r\n";

    @LocalServerPort
    int port;

    ApiClient api;
    int before;

    /** The first class that needs this application also starts it. Warnings of the start are not about a request. */
    @BeforeEach
    void connect(CapturedOutput output) {
        api = new ApiClient(port);
        before = output.getAll().length();
    }

    @ParameterizedTest
    @CsvSource({
        "/test/failure, no",
        "/test/buffered-failure, no",
        "/test/async-failure, no",
        "/test/ok, runtime",
        "/test/ok, servlet",
        "/test/ok, io",
        "/test/ok, error"
    })
    void errorIsLoggedOnceWithoutItsMessages(String uri, String filterFailure, CapturedOutput output) {
        var answer = filterFailure.equals("no")
                ? api.get(uri, "X-Request-ID", ID)
                : api.get(uri, "X-Request-ID", ID, ErrorEndpoints.FAIL_HEADER, filterFailure);

        assertThat(answer.status()).isEqualTo(500);
        assertThat(answer.json()).containsEntry("code", "INTERNAL_ERROR").containsEntry("requestId", ID);
        assertThat(answer.body()).doesNotContain(ErrorEndpoints.SECRET);
        assertSafeAndUseful(output);
    }

    /**
     * The status 200 is already sent, so only a broken connection can tell the client that the rest is missing. Spring
     * and the container would both log the exception with its message here. Without the timeout a client that waits for
     * the rest would pass, because the container gives up after a minute.
     */
    @Timeout(10)
    @ParameterizedTest
    @CsvSource({
        "/test/late-failure, no",
        "/test/late-conflict, no",
        "/test/late-denied, no",
        "/test/late-with-length, no",
        "/test/late-stream, no",
        "/test/late-json, no",
        "/test/ok, late"
    })
    void responseThatFailsHalfwayNeverLooksComplete(String uri, String filterFailure, CapturedOutput output)
            throws Exception {
        var headers = new String[] {"X-Request-ID", ID, ErrorEndpoints.FAIL_HEADER, filterFailure};

        assertThatThrownBy(() -> api.get(uri, headers)).hasStackTraceContaining("IOException");
        assertSafeAndUseful(output);
        assertThat(output.getAll().lines().filter(line -> line.contains("GET " + uri + " 200 ")))
                .singleElement()
                .asString()
                .contains("[" + ID + "]");

        // The same on the wire: the part, but neither the end mark of a chunked body nor an error added to it.
        assertThat(api.raw(uri, headers))
                .startsWith("HTTP/1.1 200 ")
                .contains("X-Request-ID: " + ID)
                .doesNotContain(END_OF_CHUNKS, "INTERNAL_ERROR", ErrorEndpoints.SECRET);
    }

    @ParameterizedTest
    @CsvSource({"/test/written, part, true", "/test/stream, part, true", "/test/async, '[\"done\"]', false"})
    void successfulResponseIsComplete(String uri, String body, boolean chunked, CapturedOutput output)
            throws Exception {
        assertThat(api.get(uri).body()).isEqualTo(body);
        assertThat(api.raw(uri)).startsWith("HTTP/1.1 200 ").endsWith(body + (chunked ? END_OF_CHUNKS : ""));
        assertThat(problems(output)).isEmpty();
    }

    /** Otherwise the thread of /test/stream races with the thread that writes them, and the test above fails at times. */
    @Test
    void securityHeadersAreWrittenBeforeAStreamCanStart() {
        assertThat(api.get("/test/headers").body())
                .contains("X-Content-Type-Options", "X-XSS-Protection", "Cache-Control", "X-Frame-Options");
    }

    @ParameterizedTest
    @CsvSource({"/test/conflict, 409", "/test/items/not-a-uuid, 400"})
    void mistakeOfTheClientIsNotLoggedAsAnError(String uri, int status, CapturedOutput output) {
        assertThat(api.get(uri).status()).isEqualTo(status);
        assertThat(problems(output)).isEmpty();
    }

    /** The only exception that the container still receives. It treats this as a mistake of the client. */
    @Test
    void brokenRequestIsNotAnErrorOfTheServer(CapturedOutput output) {
        var answer = api.get("/test/ok", "X-Request-ID", ID, ErrorEndpoints.FAIL_HEADER, "connection");

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.json()).containsEntry("code", "MALFORMED_REQUEST");
        assertThat(answer.body()).doesNotContain(ErrorEndpoints.SECRET);
        assertThat(output).doesNotContain(ErrorEndpoints.SECRET);
        assertThat(problems(output)).isEmpty();
    }

    private void assertSafeAndUseful(CapturedOutput output) {
        assertThat(output).doesNotContain(ErrorEndpoints.SECRET, "SELECT", "Key (email)");
        assertThat(problems(output)).singleElement().asString().contains(" ERROR ", "[" + ID + "]", "Request failed");
        assertThat(output)
                .contains(
                        "java.lang.IllegalStateException",
                        "Caused by: ",
                        "java.sql.SQLException",
                        "23505",
                        "Suppressed: ",
                        "java.lang.UnsupportedOperationException",
                        "java.lang.IllegalArgumentException",
                        "at com.cun.fixture.ErrorEndpoints.failure(ErrorEndpoints.java:");
    }

    private List<String> problems(CapturedOutput output) {
        return output.getAll()
                .substring(before)
                .lines()
                .filter(line -> line.matches("\\d{4}-\\S+ +(WARN|ERROR) .*"))
                .toList();
    }
}
