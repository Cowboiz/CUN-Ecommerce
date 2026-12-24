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
 * <p>The ID helps to find log lines. A client can choose it, so it proves nothing and need not be unique.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-ID";
    static final String MDC_KEY = "requestId";

    private static final String ID_ATTRIBUTE = RequestIdFilter.class.getName() + ".id";
    private static final String START_ATTRIBUTE = RequestIdFilter.class.getName() + ".start";
    private static final Pattern ACCEPTED = Pattern.compile("[A-Za-z0-9_-]{8,64}");
    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);

    /** The ID of this request, also during error and async dispatches. */
    public static String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(ID_ATTRIBUTE);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var firstDispatch = requestId(request) == null;
        if (firstDispatch) {
            request.setAttribute(ID_ATTRIBUTE, chooseId(request));
            request.setAttribute(START_ATTRIBUTE, System.nanoTime());
        }
        // The container reuses threads. Closing removes the ID, so that the next request cannot inherit it.
        try (var context = MDC.putCloseable(MDC_KEY, requestId(request))) {
            response.setHeader(HEADER, requestId(request));
            try {
                chain.doFilter(request, response);
            } catch (InvalidParameterException error) {
                // Parameters that cannot be decoded: a mistake of the client. The exception quotes them, so no log.
                if (response.isCommitted()) {
                    throw error;
                }
                response.sendError(error.getErrorCode());
            } catch (ServletException | RuntimeException error) {
                // Failed outside a controller. Logged here, because the container would do it after the ID is removed.
                log.error("Request failed outside a controller", error);
                if (response.isCommitted()) {
                    throw error;
                }
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
            // Once per request: not before an async request has its result, and not again for its error page. The error
            // page is the first dispatch when the container itself rejects a request, such as TRACE.
            if (!request.isAsyncStarted() && (firstDispatch || request.getDispatcherType() != DispatcherType.ERROR)) {
                logCompletion(request, response);
            }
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
