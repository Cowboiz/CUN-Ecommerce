package com.cun.ecommerce.common;

import org.springframework.http.HttpStatus;

/**
 * Technical errors that any request can cause. The names are part of the API: clients decide by them, so never rename
 * one. Codes with a business meaning belong to the module that owns the rule.
 */
public enum ErrorCode {
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "The request could not be read."),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Some values are missing or invalid."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Log in to continue."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "You are not allowed to do this."),
    CSRF_TOKEN_INVALID(HttpStatus.FORBIDDEN, "The CSRF token is missing or no longer valid."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Nothing was found at this address."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This address does not support the request method."),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "The requested response format is not available."),
    CONTENT_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "The request body is too large."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "The format of the request body is not supported."),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong. Try again later.");

    private final HttpStatus status;
    private final String detail;

    ErrorCode(HttpStatus status, String detail) {
        this.status = status;
        this.detail = detail;
    }

    HttpStatus status() {
        return status;
    }

    String detail() {
        return detail;
    }
}
