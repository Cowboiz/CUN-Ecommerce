package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.AccountDetails;
import com.cun.ecommerce.identity.internal.application.LoginService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SessionController {

    private final LoginService logins;
    private final AccountSession session;
    private final CsrfTokens csrfTokens;

    SessionController(LoginService logins, AccountSession session, CsrfTokens csrfTokens) {
        this.logins = logins;
        this.session = session;
        this.csrfTokens = csrfTokens;
    }

    @Operation(
            operationId = "login",
            tags = "Authentication",
            summary = "Log in",
            description = "Starts a new session and ends the one that the browser had. The CSRF token ends too:"
                    + " call `GET /api/v1/auth/me` before the next change.")
    @ApiResponse(
            responseCode = "200",
            description = "Logged in.",
            headers =
                    @Header(
                            name = "Set-Cookie",
                            description = "The session cookie, and the removal of XSRF-TOKEN.",
                            schema = @Schema(type = "string")))
    @ApiResponse(
            responseCode = "401",
            description = "INVALID_CREDENTIALS: unknown address or wrong password. The answer does not say which.")
    @ApiResponse(
            responseCode = "403",
            description = "ACCOUNT_LOCKED: the password is correct, but the account is locked."
                    + " CSRF_TOKEN_INVALID: get a new token and repeat once.")
    @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED: too many failed attempts, or the server is busy.",
            headers =
                    @Header(
                            name = "Retry-After",
                            description = "Seconds to wait.",
                            schema = @Schema(type = "integer", minimum = "1")))
    @PostMapping(
            path = "/api/v1/auth/login",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    UserResponse login(
            @Valid @RequestBody LoginRequest credentials, HttpServletRequest request, HttpServletResponse response) {
        var login = logins.login(credentials.email(), credentials.password(), request.getRemoteAddr());
        session.start(login, request, response);
        return UserResponse.of(login.account());
    }

    @Operation(
            operationId = "logout",
            tags = "Authentication",
            summary = "Log out",
            description = "Ends this session only. The CSRF token ends too.",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(
            responseCode = "204",
            description = "Logged out.",
            headers =
                    @Header(
                            name = "Set-Cookie",
                            description = "Removes the session cookie and XSRF-TOKEN.",
                            schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: there was no session. Treat it as logged out.")
    @PostMapping("/api/v1/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        session.end(request, response);
    }

    @Operation(
            operationId = "currentUser",
            tags = "Authentication",
            summary = "Who is logged in",
            description =
                    "With a login, sets the cookie XSRF-TOKEN to the token of this session if the browser has another one"
                            + " or none. For a guest, sets it if there is none. The 401 for a session that has just been ended"
                            + " sets no cookie: ask again.",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "200", description = "The user of this session.")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: nobody. Normal for a guest.")
    @GetMapping(path = "/api/v1/auth/me", produces = MediaType.APPLICATION_JSON_VALUE)
    UserResponse me(
            @Parameter(hidden = true) @AuthenticationPrincipal AccountDetails account,
            HttpServletRequest request,
            HttpServletResponse response) {
        csrfTokens.give(request, response);
        return UserResponse.of(account);
    }
}
