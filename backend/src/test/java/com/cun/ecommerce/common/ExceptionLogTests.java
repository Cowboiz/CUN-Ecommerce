package com.cun.ecommerce.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cun.fixture.ApiClient;
import com.cun.fixture.ErrorEndpoints;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

    @LocalServerPort
    int port;

    ApiClient api;

    @BeforeEach
    void connect() {
        api = new ApiClient(port);
    }

    @ParameterizedTest
    @CsvSource({
        "/test/failure, no",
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

    /** Spring itself reports that it can no longer send an error, and would quote the exception. */
    @Test
    void errorInAControllerAfterTheResponseHasStarted(CapturedOutput output) {
        assertThat(api.get("/test/late-failure", "X-Request-ID", ID).body()).isEqualTo("part");

        assertSafeAndUseful(output);
    }

    /** The container must close the connection, so that the client notices, but would log what it receives. */
    @Test
    void errorInAFilterAfterTheResponseHasStarted(CapturedOutput output) {
        assertThatThrownBy(() -> api.get("/test/ok", "X-Request-ID", ID, ErrorEndpoints.FAIL_HEADER, "late"))
                .hasStackTraceContaining("IOException");

        assertSafeAndUseful(output);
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

    private static void assertSafeAndUseful(CapturedOutput output) {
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

    private static List<String> problems(CapturedOutput output) {
        return output.getAll()
                .lines()
                .filter(line -> line.matches("\\d{4}-\\S+ +(WARN|ERROR) .*"))
                .toList();
    }
}
