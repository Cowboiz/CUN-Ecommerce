package com.cun.ecommerce.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.FilterChain;
import java.io.IOException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** What cannot be seen from outside: the state of the thread after a request. */
class RequestIdFilterTests {

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/path");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void clean() {
        MDC.clear();
    }

    @Test
    void threadIsCleanAfterSuccess() throws Exception {
        new RequestIdFilter()
                .doFilter(
                        request,
                        response,
                        (req, res) -> assertThat(MDC.get("requestId"))
                                .isNotNull()
                                .isEqualTo(response.getHeader("X-Request-ID")));

        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void threadIsCleanAfterAnError() throws Exception {
        new RequestIdFilter().doFilter(request, response, failing(new IllegalStateException()));

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(MDC.get("requestId")).isNull();
    }

    /** The answer is already on its way. Only a broken connection can tell the client that it is incomplete. */
    @Test
    void errorAfterTheResponseHasStartedReachesTheContainer() {
        response.setCommitted(true);

        assertThatThrownBy(() ->
                        new RequestIdFilter().doFilter(request, response, failing(new IllegalStateException("late"))))
                .hasMessage("late");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void brokenConnectionReachesTheContainer() {
        assertThatThrownBy(() -> new RequestIdFilter().doFilter(request, response, failing(new IOException("closed"))))
                .hasMessage("closed");
        assertThat(MDC.get("requestId")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"valid-id-1\r\nSet-Cookie: a=b", "valid-id-1\nINFO forged line", "valid-id-1\u0000", ""})
    void controlCharactersAreNeverAccepted(String id) throws Exception {
        request.addHeader("X-Request-ID", id);

        new RequestIdFilter().doFilter(request, response, (req, res) -> {});

        assertThat(response.getHeader("X-Request-ID")).matches("[0-9a-f-]{36}");
    }

    @ParameterizedTest
    @CsvSource({
        "/orders;jsessionid=secret/items;v=1, /orders/items",
        "//other.example/a, /other.example/a",
        "/a%0d%0ab, /a%0d%0ab",
        "/a%zz|b, /a_zz_b",
        "*, *"
    })
    void pathIsSafeForLogsAndResponses(String path, String expected) {
        assertThat(RequestPath.safe(path)).isEqualTo(expected);
    }

    @Test
    void longPathIsCut() {
        assertThat(RequestPath.safe("/" + "%41".repeat(100))).hasSize(200).endsWith("%41_");
        assertThat(RequestPath.safe("/a\nb")).isEqualTo("/a_b");
    }

    private static FilterChain failing(Exception error) {
        return (req, res) -> {
            if (error instanceof IOException io) {
                throw io;
            }
            throw (RuntimeException) error;
        };
    }
}
