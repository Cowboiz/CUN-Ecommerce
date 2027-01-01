package com.cun.fixture;

import com.cun.ecommerce.config.OwnRules;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.io.IOException;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.apache.coyote.BadRequestException;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Endpoints that fail in every way the API must report. They exist only in tests, under /test, with their own filter
 * chain. The production chain is not changed: everything outside /test stays denied.
 */
@Configuration(proxyBeanMethods = false)
@Import(ErrorEndpoints.Endpoints.class)
public class ErrorEndpoints {

    /** Appears in requests and exceptions. No response may contain it. */
    public static final String SECRET = "sensitive-value";

    /** Logs the caller in, without a password and without a session. */
    public static final String USER_HEADER = "X-Test-User";

    /** Makes a filter fail, so that the error happens outside Spring MVC. The value says how. */
    public static final String FAIL_HEADER = "X-Test-Fail";

    /** Has a secret in every place where an exception can have text. */
    static IllegalStateException failure() {
        var cause = new SQLException("Key (email)=(" + SECRET + "-in-cause) already exists", "23505");
        cause.addSuppressed(new IllegalArgumentException(SECRET + "-suppressed-in-cause"));
        var failure = new IllegalStateException("SELECT * FROM account WHERE token = '" + SECRET + "'", cause);
        failure.addSuppressed(new UnsupportedOperationException(SECRET + "-suppressed"));
        return failure;
    }

    private static void startResponse(HttpServletResponse response) throws IOException {
        response.getWriter().write("part");
        response.flushBuffer();
    }

    @Bean
    @Order(1)
    SecurityFilterChain testChain(
            HttpSecurity http, AuthenticationEntryPoint unauthenticated, AccessDeniedHandler denied) throws Exception {
        return http.securityMatcher("/test/**")
                .authorizeHttpRequests(requests -> requests.requestMatchers("/test/admin")
                        .hasRole("ADMIN")
                        .anyRequest()
                        .permitAll())
                .exceptionHandling(errors ->
                        errors.authenticationEntryPoint(unauthenticated).accessDeniedHandler(denied))
                .csrf(CsrfConfigurer::spa)
                .headers(headers -> headers.withObjectPostProcessor(new EagerHeaders()))
                .requestCache(AbstractHttpConfigurer::disable)
                .addFilterBefore(new HeaderFilter(), AnonymousAuthenticationFilter.class)
                .build();
    }

    /**
     * Only this chain has streaming endpoints. Normally Spring Security writes its headers when the chain returns, while
     * the thread of a StreamingResponseBody may already send the same response. Tomcat's headers are not thread-safe, so
     * headers were lost and sometimes the connection broke (spring-security#15510). Here they are written first.
     */
    private static class EagerHeaders implements ObjectPostProcessor<HeaderWriterFilter> {
        @Override
        public <O extends HeaderWriterFilter> O postProcess(O filter) {
            filter.setShouldWriteHeadersEagerly(true);
            return filter;
        }
    }

    static class HeaderFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            if (request.getHeader(FAIL_HEADER) != null) {
                switch (request.getHeader(FAIL_HEADER)) {
                    case "no" -> {}
                    case "parameters" -> request.getParameterMap();
                    case "io" -> throw new IOException(SECRET, failure());
                    case "servlet" -> throw new ServletException(SECRET, failure());
                    case "error" -> throw new AssertionError(SECRET, failure());
                    case "connection" -> throw new BadRequestException(SECRET, failure());
                    case "late" -> {
                        startResponse(response);
                        throw failure();
                    }
                    default -> throw failure();
                }
            }
            if (request.getHeader(USER_HEADER) != null) {
                SecurityContextHolder.getContext()
                        .setAuthentication(new TestingAuthenticationToken("test", null, "ROLE_CUSTOMER"));
            }
            chain.doFilter(OwnRules.accept(request), response);
        }
    }

    @RestController
    static class Endpoints {

        @GetMapping(value = "/test/ok", produces = MediaType.APPLICATION_JSON_VALUE)
        Map<String, String> ok() {
            return Map.of("requestId", String.valueOf(MDC.get("requestId")));
        }

        @PostMapping("/test/form")
        void form(@Valid @RequestBody Form form) {}

        @GetMapping("/test/filter")
        void filter(@Valid @ModelAttribute Filter filter) {}

        @GetMapping("/test/items/{id}")
        void item(@PathVariable UUID id) {}

        @GetMapping("/test/search")
        void search(
                @RequestParam String q, @RequestParam(name = "max-price", defaultValue = "1") @Min(1) long maxPrice) {}

        @GetMapping("/test/failure")
        void failure() {
            throw ErrorEndpoints.failure();
        }

        /** The status 200 and a part of the body are already sent when it fails. */
        @GetMapping("/test/late-failure")
        void lateFailure(HttpServletResponse response) throws IOException {
            startResponse(response);
            throw ErrorEndpoints.failure();
        }

        /** Fails with a mistake of the client, which is normally not logged. */
        @GetMapping("/test/late-conflict")
        void lateConflict(HttpServletResponse response) throws IOException {
            startResponse(response);
            throw new ResponseStatusException(HttpStatus.CONFLICT, SECRET, ErrorEndpoints.failure());
        }

        /** Spring Security handles this error, not the controller advice. */
        @GetMapping("/test/late-denied")
        void lateDenied(HttpServletResponse response) throws IOException {
            startResponse(response);
            throw new AccessDeniedException(SECRET, ErrorEndpoints.failure());
        }

        @GetMapping("/test/late-with-length")
        void lateWithLength(HttpServletResponse response) throws IOException {
            response.setContentLength(100);
            startResponse(response);
            throw ErrorEndpoints.failure();
        }

        /** Fails on another thread, after more than the response buffer holds. Spring ignores flush() here. */
        @GetMapping("/test/late-stream")
        StreamingResponseBody lateStream() {
            return body -> {
                body.write(new byte[10_000]);
                throw ErrorEndpoints.failure();
            };
        }

        /** Fails while Spring writes the result, after more than the response buffer holds. */
        @GetMapping(value = "/test/late-json", produces = MediaType.APPLICATION_JSON_VALUE)
        List<Item> lateJson() {
            return IntStream.range(0, 10_000).mapToObj(Item::new).toList();
        }

        /** Nothing is sent yet when it fails: the part is only in the buffer. */
        @GetMapping("/test/buffered-failure")
        void bufferedFailure(HttpServletResponse response) throws IOException {
            response.getOutputStream().print("part");
            throw ErrorEndpoints.failure();
        }

        @GetMapping("/test/written")
        void written(HttpServletResponse response) throws IOException {
            startResponse(response);
        }

        @GetMapping("/test/stream")
        StreamingResponseBody stream() {
            return body -> body.write("part".getBytes(StandardCharsets.US_ASCII));
        }

        /** The headers that the response already has when a controller starts. */
        @GetMapping("/test/headers")
        List<String> headers(HttpServletResponse response) {
            return List.copyOf(response.getHeaderNames());
        }

        @GetMapping("/test/conflict")
        void conflict() {
            throw new ResponseStatusException(HttpStatus.CONFLICT, SECRET);
        }

        @GetMapping("/test/denied")
        void denied() {
            throw new AccessDeniedException(SECRET);
        }

        @GetMapping("/test/admin")
        void admin() {}

        @GetMapping("/test/async")
        Callable<List<String>> async() {
            return () -> List.of("done");
        }

        @GetMapping("/test/async-failure")
        Callable<List<String>> asyncFailure() {
            return () -> {
                throw ErrorEndpoints.failure();
            };
        }
    }

    record Item(int number) {
        public String getName() {
            if (number == 9_999) {
                throw failure();
            }
            return "item";
        }
    }

    @PasswordNotName
    record Form(
            @NotBlank String name,
            @Min(1) int quantity,

            @Pattern(regexp = "[0-9]+", message = "must contain only digits")
            String password) {}

    record Filter(@Min(1) int size) {}

    @Constraint(validatedBy = PasswordNotNameValidator.class)
    @Retention(RetentionPolicy.RUNTIME)
    @interface PasswordNotName {
        String message() default "name and password must differ";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    static class PasswordNotNameValidator implements ConstraintValidator<PasswordNotName, Form> {
        @Override
        public boolean isValid(Form form, ConstraintValidatorContext context) {
            return form.name() == null || !form.name().equals(form.password());
        }
    }
}
