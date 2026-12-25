package com.cun.ecommerce.common;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

/** The path of a request in a form that is safe for logs and responses, whatever the client sent. */
final class RequestPath {

    private static final int MAX_LENGTH = 200;

    private RequestPath() {}

    /** The path that the client asked for. During an error dispatch the request itself points to /error. */
    static String of(HttpServletRequest request) {
        var original = (String) request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        return safe(original == null ? request.getRequestURI() : original);
    }

    /** Expects the path without a query string, as from {@code getRequestURI()}. */
    static String safe(String path) {
        // Path parameters can contain a session ID: /orders;jsessionid=...
        var safe = path.replaceAll(";[^/]*", "").replaceAll("/{2,}", "/");
        if (safe.length() > MAX_LENGTH) {
            safe = safe.substring(0, MAX_LENGTH);
        }
        return safe.replaceAll("%(?![0-9A-Fa-f]{2})", "_").replaceAll("[^A-Za-z0-9\\-._~!$&'()*+,=:@%/]", "_");
    }
}
