package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.PasswordResetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PasswordResetController {

    private final PasswordResetService resets;

    PasswordResetController(PasswordResetService resets) {
        this.resets = resets;
    }

    @Operation(
            operationId = "requestPasswordReset",
            tags = "Authentication",
            summary = "Ask for a reset link",
            description =
                    "Sends an email if the address has an active account. The answer is the same in every case, also"
                            + " when no email is sent because the account has had several in the last hour.")
    @ApiResponse(responseCode = "202", description = "Accepted. Says nothing about the account.")
    @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED: too many requests from this network.",
            headers =
                    @Header(
                            name = "Retry-After",
                            description = "Seconds to wait.",
                            schema = @Schema(type = "integer", minimum = "1")))
    @PostMapping(path = "/api/v1/auth/password-reset-requests", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    void request(@Valid @RequestBody PasswordResetRequest request, HttpServletRequest connection) {
        resets.request(request.email(), connection.getRemoteAddr());
    }

    @Operation(
            operationId = "resetPassword",
            tags = "Authentication",
            summary = "Set a new password with a reset link",
            description = "Ends all sessions of the account and does not log in.")
    @ApiResponse(responseCode = "204", description = "The password is changed. Log in with it.")
    @ApiResponse(
            responseCode = "400",
            description = "RESET_LINK_INVALID: malformed, unknown, used, expired or replaced, or the account is locked."
                    + " VALIDATION_FAILED with `errors`: the link still works. MALFORMED_REQUEST.")
    @ApiResponse(
            responseCode = "429",
            description =
                    "RATE_LIMITED: too many requests from this network, or the server is busy. The link still works.",
            headers =
                    @Header(
                            name = "Retry-After",
                            description = "Seconds to wait.",
                            schema = @Schema(type = "integer", minimum = "1")))
    @PostMapping(path = "/api/v1/auth/password-resets", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody NewPasswordRequest request, HttpServletRequest connection) {
        resets.reset(request.token(), request.newPassword(), connection.getRemoteAddr());
    }
}
