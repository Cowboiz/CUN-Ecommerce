package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.RegistrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class RegistrationController {

    private final RegistrationService registration;

    RegistrationController(RegistrationService registration) {
        this.registration = registration;
    }

    @Operation(
            operationId = "register",
            tags = "Authentication",
            summary = "Create a customer account",
            description = "Does not log in. Unknown fields, such as a role, are ignored.")
    @ApiResponse(responseCode = "201", description = "The account exists. The client is not logged in.")
    @ApiResponse(responseCode = "409", description = "EMAIL_TAKEN: the address has an account, in any letter case.")
    @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED: too many registrations from this network, or the server is busy.",
            headers =
                    @Header(
                            name = "Retry-After",
                            description = "Seconds to wait.",
                            schema = @Schema(type = "integer", minimum = "1")))
    @PostMapping(
            path = "/api/v1/auth/register",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest connection) {
        var account = registration.register(
                request.email(), request.password(), request.displayName(), connection.getRemoteAddr());
        // No Location: the account has no address of its own, and /auth/me belongs to whoever is logged in.
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.of(account));
    }
}
