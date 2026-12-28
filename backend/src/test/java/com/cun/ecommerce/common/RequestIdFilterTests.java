package com.cun.ecommerce.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.apache.catalina.connector.ClientAbortException;
import org.apache.coyote.CloseNowException;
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

    /** Error and async dispatches are the same request. The container keeps its attributes. */
    @Test
    void correlationIdStaysForAllDispatchesOfARequest() throws Exception {
        var ids = new ArrayList<UUID>();
        for (var dispatch : List.of(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR)) {
            request.setDispatcherType(dispatch);
            // The filter marks a request that it is working on, and removes the mark at the end.
            new RequestIdFilter()
                    .doFilter(request, response, (req, res) -> ids.add(RequestIdFilter.currentCorrelationId()));
            assertThat(RequestIdFilter.currentCorrelationId()).isNull();
        }

        assertThat(ids).hasSize(3).doesNotContainNull().containsOnly(ids.getFirst());
    }

    /** Also if the client sends a valid UUID, under any name that could be meant. */
    @ParameterizedTest
    @ValueSource(strings = {"X-Request-ID", "X-Correlation-ID", "Correlation-ID", "correlationId"})
    void correlationIdIsNeverTakenFromTheClient(String name) throws Exception {
        var sent = UUID.randomUUID();
        var ids = new HashSet<UUID>();
        for (int i = 0; i < 2; i++) {
            var again = new MockHttpServletRequest("GET", "/path");
            again.addHeader(name, sent.toString());
            again.addParameter(name, sent.toString());
            again.setCookies(new Cookie(name, sent.toString()));
            var answer = new MockHttpServletResponse();
            new RequestIdFilter()
                    .doFilter(again, answer, (req, res) -> ids.add(RequestIdFilter.currentCorrelationId()));

            // The contract of the request ID is unchanged, and the answer does not show the other one.
            assertThat(answer.getHeader("X-Request-ID").equals(sent.toString())).isEqualTo(name.equals("X-Request-ID"));
            assertThat(answer.getHeaderNames()).containsExactly("X-Request-ID");
            assertThat(ids).noneMatch(id -> id.toString().equals(answer.getHeader("X-Request-ID")));
        }
        assertThat(ids).hasSize(2).doesNotContainNull().doesNotContain(sent);
    }

    @Test
    void accountOfARequestIsNotLeftForTheNext() throws Exception {
        var account = UUID.randomUUID();
        for (var failure : new RuntimeException[] {null, new IllegalStateException()}) {
            new RequestIdFilter().doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (req, res) -> {
                RequestIdFilter.logAccount(account);
                assertThat(MDC.get("accountId")).isEqualTo(account.toString());
                if (failure != null) {
                    throw failure;
                }
            });
            assertThat(MDC.get("accountId")).isNull();
        }
    }

    /** Spring Security wraps an Error of its own filters, but other filters are outside. The container would log it raw. */
    @Test
    void errorNeverReachesTheContainer() throws Exception {
        new RequestIdFilter().doFilter(request, response, (req, res) -> {
            throw new AssertionError("sensitive-value");
        });

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(MDC.get("requestId")).isNull();
    }

    /** The container closes the connection for this exception. It must not get the original, which it would log. */
    @Test
    void errorAfterTheResponseHasStartedReachesTheContainer() {
        response.setCommitted(true);

        assertThatThrownBy(() ->
                        new RequestIdFilter().doFilter(request, response, failing(new IllegalStateException("late"))))
                .isExactlyInstanceOf(CloseNowException.class)
                .hasMessage(null)
                .hasNoCause();
        assertThat(MDC.get("requestId")).isNull();
    }

    /** A controller advice handles the error, so the filter does not see it. */
    @Test
    void responseAbortedByAControllerAdviceReachesTheContainer() {
        assertThatThrownBy(() ->
                        new RequestIdFilter().doFilter(request, response, (req, res) -> RequestIdFilter.abort(request)))
                .isExactlyInstanceOf(CloseNowException.class)
                .hasMessage(null)
                .hasNoCause();
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void brokenConnectionReachesTheContainer() {
        assertThatThrownBy(() ->
                        new RequestIdFilter().doFilter(request, response, failing(new ClientAbortException("closed"))))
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
