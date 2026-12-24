package com.cun.ecommerce.common;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Translates exceptions from controllers. The base class knows the status and headers for each exception of Spring MVC;
 * this class replaces the body. Errors outside controllers: SecurityProblemHandler and ProblemErrorController.
 */
@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Left to Spring Security, which alone knows whether 401 or 403 is right. */
    @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
    void leaveToSpringSecurity(RuntimeException error) {
        throw error;
    }

    /** Parameters that cannot be decoded. Tomcat reports this mistake of the client with an unchecked exception. */
    @ExceptionHandler(InvalidParameterException.class)
    ResponseEntity<Object> handleUndecodableParameter(InvalidParameterException error, WebRequest request) {
        return handleExceptionInternal(
                error, null, new HttpHeaders(), HttpStatusCode.valueOf(error.getErrorCode()), request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception error, WebRequest request) {
        return handleExceptionInternal(error, null, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException error, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return invalid(error, error.getAllErrors().stream().map(FieldViolation::of), headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException error, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (error.isForReturnValue()) {
            return handleExceptionInternal(error, null, headers, status, request);
        }
        return invalid(
                error,
                error.getParameterValidationResults().stream().flatMap(GlobalExceptionHandler::violations),
                headers,
                request);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(
            MissingServletRequestParameterException error,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        return invalid(error, Stream.of(new FieldViolation(error.getParameterName(), "is required")), headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException error, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var name = error instanceof MethodArgumentTypeMismatchException argument
                ? argument.getName()
                : error.getPropertyName();
        return invalid(error, Stream.of(new FieldViolation(name, FieldViolation.WRONG_FORMAT)), headers, request);
    }

    /** All other methods end here. The body proposed by Spring is ignored, because it can quote the exception. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception error, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respond(
                error, Problems.create(status, ((ServletWebRequest) request).getRequest()), headers, status, request);
    }

    private ResponseEntity<Object> invalid(
            Exception error, Stream<FieldViolation> violations, HttpHeaders headers, WebRequest request) {
        var problem = Problems.create(ErrorCode.VALIDATION_FAILED, ((ServletWebRequest) request).getRequest());
        problem.setProperty("errors", sorted(violations));
        return respond(error, problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    private ResponseEntity<Object> respond(
            Exception error, ProblemDetail problem, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var response = ((ServletWebRequest) request).getResponse();
        var tooLate = response != null && response.isCommitted();
        if (status.is5xxServerError() || tooLate) {
            log.error("Request failed", LoggableException.of(error));
        }
        if (tooLate) {
            // Spring would only quote the exception in the log, and the partial response would end like a complete one.
            RequestIdFilter.abort(((ServletWebRequest) request).getRequest());
            return null;
        }
        var all = new HttpHeaders(headers);
        // Set explicitly, so that the error is sent even if the client accepts only other formats.
        all.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return super.handleExceptionInternal(error, problem, all, status, request);
    }

    /** Bean Validation reports in no fixed order. */
    private static List<FieldViolation> sorted(Stream<FieldViolation> violations) {
        return violations
                .sorted(Comparator.comparing(FieldViolation::field, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(FieldViolation::message))
                .toList();
    }

    private static Stream<FieldViolation> violations(ParameterValidationResult result) {
        if (result instanceof ParameterErrors object) {
            return object.getAllErrors().stream().map(FieldViolation::of);
        }
        var name = nameForClient(result.getMethodParameter());
        return result.getResolvableErrors().stream().map(error -> new FieldViolation(name, error.getDefaultMessage()));
    }

    /** The name in the annotation, such as @RequestParam("max-price"), otherwise the name in Java. */
    private static String nameForClient(MethodParameter parameter) {
        for (var annotation : parameter.getParameterAnnotations()) {
            if (AnnotationUtils.getValue(annotation, "name") instanceof String name && !name.isEmpty()) {
                return name;
            }
        }
        return parameter.getParameterName();
    }
}
