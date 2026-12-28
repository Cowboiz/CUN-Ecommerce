package com.cun.ecommerce.common;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.apache.coyote.BadRequestException;
import org.apache.coyote.CloseNowException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request an ID, puts it into the response header and into every log line of the request, and logs the
 * result. It is the outermost filter, so requests that Spring Security denies have an ID too.
 *
 * <p>The ID helps to find log lines. A client can choose it, so it proves nothing and need not be unique. Therefore each request
 * also gets a correlation ID that only the server creates. It is in the same log lines and in the audit log, and never in an answer.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-ID";
    static final String MDC_KEY = "requestId";
    static final String CORRELATION_KEY = "correlationId";
    static final String ACCOUNT_KEY = "accountId";

    private static final String ID_ATTRIBUTE = RequestIdFilter.class.getName() + ".id";
    private static final String CORRELATION_ATTRIBUTE = RequestIdFilter.class.getName() + ".correlation";
    private static final String START_ATTRIBUTE = RequestIdFilter.class.getName() + ".start";
    private static final String ABORTED_ATTRIBUTE = RequestIdFilter.class.getName() + ".aborted";
    private static final Pattern ACCEPTED = Pattern.compile("[A-Za-z0-9_-]{8,64}");
    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);

    /**
     * Adds the account to the following log lines of this request. Only for an account that was just verified, never for an ID
     * that the client has sent.
     */
    public static void logAccount(UUID accountId) {
        MDC.put(ACCOUNT_KEY, accountId.toString());
    }

    /** The ID of this request, also during error and async dispatches. */
    public static String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(ID_ATTRIBUTE);
    }

    /** The correlation ID of the request that this thread works for, or null if there is none, as in a command. */
    public static UUID currentCorrelationId() {
        var id = MDC.get(CORRELATION_KEY);
        return id == null ? null : UUID.fromString(id);
    }

    /**
     * For a failure after a part of the response is sent. The status can no longer change, so the connection is closed
     * when the request leaves this filter. Only that tells the client that the rest is missing.
     */
    static void abort(HttpServletRequest request) {
        request.setAttribute(ABORTED_ATTRIBUTE, true);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getAttribute(ABORTED_ATTRIBUTE) != null) {
            // The container tries to add its error page to a response that is half sent. Then it closes the connection.
            return;
        }
        var firstDispatch = requestId(request) == null;
        if (firstDispatch) {
            request.setAttribute(ID_ATTRIBUTE, chooseId(request));
            request.setAttribute(CORRELATION_ATTRIBUTE, UUID.randomUUID().toString());
            request.setAttribute(START_ATTRIBUTE, System.nanoTime());
        }
        // The container reuses threads. The end removes all IDs, so that the next request cannot inherit them.
        try (var context = MDC.putCloseable(MDC_KEY, requestId(request));
                var correlation =
                        MDC.putCloseable(CORRELATION_KEY, (String) request.getAttribute(CORRELATION_ATTRIBUTE))) {
            response.setHeader(HEADER, requestId(request));
            try {
                chain.doFilter(request, response);
            } catch (BadRequestException error) {
                // The connection broke or the body is not valid HTTP. The container answers this without an error log.
                throw error;
            } catch (ServletException | IOException | RuntimeException | Error error) {
                answerFailure(error, request, response);
            }
            // Once per request: not before an async request has its result, and not again for its error page. The error
            // page is the first dispatch when the container itself rejects a request, such as TRACE.
            if (!request.isAsyncStarted() && (firstDispatch || request.getDispatcherType() != DispatcherType.ERROR)) {
                logCompletion(request, response);
            }
            if (request.getAttribute(ABORTED_ATTRIBUTE) != null) {
                // Without the original error, because the container would log it with its message.
                throw new CloseNowException();
            }
        } finally {
            MDC.remove(ACCOUNT_KEY);
        }
    }

    /** An error dispatch runs after the filter has finished, and an async dispatch on another thread. */
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    private static String chooseId(HttpServletRequest request) {
        var sent = Collections.list(request.getHeaders(HEADER));
        return sent.size() == 1 && ACCEPTED.matcher(sent.getFirst()).matches()
                ? sent.getFirst()
                : UUID.randomUUID().toString();
    }

    /** Handles what no controller advice can see. Never passed on, because the container would log it with its message. */
    private static void answerFailure(Throwable error, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (error instanceof InvalidParameterException parameter && !response.isCommitted()) {
            // Parameters that cannot be decoded: a mistake of the client.
            response.sendError(parameter.getErrorCode());
            return;
        }
        log.error("Request failed outside a controller", LoggableException.of(error));
        if (response.isCommitted()) {
            abort(request);
            return;
        }
        response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    }

    private static void logCompletion(HttpServletRequest request, HttpServletResponse response) {
        // During an error dispatch the request itself says GET.
        var original = (String) request.getAttribute(RequestDispatcher.ERROR_METHOD);
        var method = original == null ? request.getMethod() : original;
        var path = RequestPath.of(request);
        var status = response.getStatus();
        var durationMs =
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - (long) request.getAttribute(START_ATTRIBUTE));
        // The fields are for JSON logs, the text for people. No query string, headers or body: they can contain
        // secrets.
        log.atInfo()
                .addKeyValue("method", method)
                .addKeyValue("path", path)
                .addKeyValue("status", status)
                .addKeyValue("durationMs", durationMs)
                .log("{} {} {} {} ms", method, path, status, durationMs);
    }
}
