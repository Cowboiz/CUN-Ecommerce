package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.common.ErrorCode;
import com.cun.ecommerce.common.Problems;
import com.cun.ecommerce.identity.internal.application.AccountLockedException;
import com.cun.ecommerce.identity.internal.application.AddressLimitReachedException;
import com.cun.ecommerce.identity.internal.application.AddressNotFoundException;
import com.cun.ecommerce.identity.internal.application.CurrentPasswordWrongException;
import com.cun.ecommerce.identity.internal.application.EmailTakenException;
import com.cun.ecommerce.identity.internal.application.InvalidCredentialsException;
import com.cun.ecommerce.identity.internal.application.LoginEndedException;
import com.cun.ecommerce.identity.internal.application.RateLimitedException;
import com.cun.ecommerce.identity.internal.application.ResetLinkInvalidException;
import com.cun.ecommerce.identity.internal.application.UnacceptablePasswordException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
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

    /** One answer for every reason, so it says nothing about the link or its account. */
    @ExceptionHandler(ResetLinkInvalidException.class)
    ResponseEntity<ProblemDetail> resetLinkInvalid(HttpServletRequest request) {
        return problem(
                Problems.create(
                        HttpStatus.BAD_REQUEST,
                        "RESET_LINK_INVALID",
                        "This link is not valid or no longer valid. Ask for a new one.",
                        request),
                new HttpHeaders());
    }

    /** Only the link or the session says whose password it is, so this rule cannot be an annotation of the request. */
    @ExceptionHandler(UnacceptablePasswordException.class)
    ResponseEntity<ProblemDetail> unacceptablePassword(
            UnacceptablePasswordException error, HttpServletRequest request) {
        var problem = Problems.create(ErrorCode.VALIDATION_FAILED, request);
        problem.setProperty("errors", List.of(Map.of("field", "newPassword", "message", error.reason())));
        return problem(problem, new HttpHeaders());
    }

    /** Not 401: the session is good. */
    @ExceptionHandler(CurrentPasswordWrongException.class)
    ResponseEntity<ProblemDetail> currentPasswordWrong(HttpServletRequest request) {
        return problem(
                Problems.create(
                        HttpStatus.BAD_REQUEST, "CURRENT_PASSWORD_WRONG", "The current password is wrong.", request),
                new HttpHeaders());
    }

    /** The same as at the start of a request. Removes no cookie: the browser may have a new session meanwhile. */
    @ExceptionHandler(LoginEndedException.class)
    ResponseEntity<ProblemDetail> loginEnded(HttpServletRequest request) {
        return problem(Problems.create(ErrorCode.UNAUTHENTICATED, request), new HttpHeaders());
    }

    @ExceptionHandler(AddressLimitReachedException.class)
    ResponseEntity<ProblemDetail> addressLimitReached(HttpServletRequest request) {
        return problem(
                Problems.create(
                        HttpStatus.CONFLICT,
                        "ADDRESS_LIMIT_REACHED",
                        "You have as many addresses as are allowed. Delete one first.",
                        request),
                new HttpHeaders());
    }

    @ExceptionHandler(AddressNotFoundException.class)
    ResponseEntity<ProblemDetail> addressNotFound(HttpServletRequest request) {
        return problem(Problems.create(ErrorCode.NOT_FOUND, request), new HttpHeaders());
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
