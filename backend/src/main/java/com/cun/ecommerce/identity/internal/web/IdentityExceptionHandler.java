package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.common.ErrorCode;
import com.cun.ecommerce.common.Problems;
import com.cun.ecommerce.identity.internal.application.AccountLockedException;
import com.cun.ecommerce.identity.internal.application.EmailTakenException;
import com.cun.ecommerce.identity.internal.application.InvalidCredentialsException;
import com.cun.ecommerce.identity.internal.application.RateLimitedException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Expected outcomes, so nothing is logged. Asked before the general handler, which would answer 500. */
@RestControllerAdvice(basePackageClasses = IdentityExceptionHandler.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class IdentityExceptionHandler {

    @ExceptionHandler(EmailTakenException.class)
    ResponseEntity<ProblemDetail> emailTaken(HttpServletRequest request) {
        return problem(
                Problems.create(
                        HttpStatus.CONFLICT, "EMAIL_TAKEN", "This email address already has an account.", request),
                new HttpHeaders());
    }

    /** Not UNAUTHENTICATED, which tells the client to show the login. */
    @ExceptionHandler(InvalidCredentialsException.class)
    ResponseEntity<ProblemDetail> invalidCredentials(HttpServletRequest request) {
        return problem(
                Problems.create(
                        HttpStatus.UNAUTHORIZED,
                        "INVALID_CREDENTIALS",
                        "The email address or the password is wrong.",
                        request),
                new HttpHeaders());
    }

    @ExceptionHandler(AccountLockedException.class)
    ResponseEntity<ProblemDetail> accountLocked(HttpServletRequest request) {
        return problem(
                Problems.create(HttpStatus.FORBIDDEN, "ACCOUNT_LOCKED", "This account is locked.", request),
                new HttpHeaders());
    }

    @ExceptionHandler(RateLimitedException.class)
    ResponseEntity<ProblemDetail> rateLimited(RateLimitedException error, HttpServletRequest request) {
        var headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(error.retryAfter().toSeconds()));
        return problem(Problems.create(ErrorCode.RATE_LIMITED, request), headers);
    }

    private static ResponseEntity<ProblemDetail> problem(ProblemDetail problem, HttpHeaders headers) {
        return ResponseEntity.status(problem.getStatus())
                .headers(headers)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
