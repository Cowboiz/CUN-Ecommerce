package com.cun.ecommerce.common;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/**
 * Creates every error response of the API, in the format of docs/API_CONTRACT.md. Nothing here takes text from an
 * exception, because such text can contain SQL, class names or input.
 */
public final class Problems {

    private Problems() {}

    public static ProblemDetail create(ErrorCode code, HttpServletRequest request) {
        return create(code.status(), code.name(), code.detail(), request);
    }

    /** For errors that are known only by their status. */
    static ProblemDetail create(HttpStatusCode status, HttpServletRequest request) {
        var known = Arrays.stream(ErrorCode.values())
                .filter(code -> code.status().isSameCodeAs(status))
                .findFirst();
        if (known.isPresent()) {
            return create(known.get(), request);
        }
        var standard = HttpStatus.resolve(status.value());
        return create(status, standard == null ? "HTTP_" + status.value() : standard.name(), null, request);
    }

    /** For codes with a business meaning, which belong to the module that owns the rule. */
    public static ProblemDetail create(HttpStatusCode status, String code, String detail, HttpServletRequest request) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("about:blank"));
        problem.setInstance(URI.create(RequestPath.of(request)));
        problem.setProperty("code", code);
        problem.setProperty("requestId", RequestIdFilter.requestId(request));
        return problem;
    }
}
