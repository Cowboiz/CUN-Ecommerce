package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.identity.internal.application.AccountDetails;
import com.cun.ecommerce.identity.internal.application.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = "session")
class ProfileController {

    private final ProfileService profile;
    private final AccountSession session;

    ProfileController(ProfileService profile, AccountSession session) {
        this.profile = profile;
        this.session = session;
    }

    @Operation(
            operationId = "changeProfile",
            tags = "Account",
            summary = "Change the display name",
            description = "Unknown fields, such as an email address or a role, are ignored.")
    @ApiResponse(responseCode = "200", description = "The changed user.")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED")
    @PatchMapping(
            path = "/api/v1/me",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    UserResponse change(
            @Parameter(hidden = true) @AuthenticationPrincipal AccountDetails account,
            @Valid @RequestBody ProfileRequest request) {
        return UserResponse.of(profile.rename(account, request.displayName()));
    }

    @Operation(
            operationId = "changePassword",
            tags = "Account",
            summary = "Change the password",
            description =
                    "Ends every session of the account. This browser gets a completely new one, which ends when the old"
                            + " one would have ended, 12 hours after the login. The CSRF token ends too: call `GET /api/v1/auth/me`"
                            + " before the next change. If that answers 401, the password is changed, but the new session could"
                            + " not be created or has ended already: log in with the new password.")
    @ApiResponse(
            responseCode = "204",
            description = "The password is changed.",
            headers =
                    @Header(
                            name = "Set-Cookie",
                            description = "The new session cookie, and the removal of XSRF-TOKEN.",
                            schema = @Schema(type = "string")))
    @ApiResponse(
            responseCode = "400",
            description = "CURRENT_PASSWORD_WRONG: the session is still good. VALIDATION_FAILED with `errors`."
                    + " MALFORMED_REQUEST.")
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED: nobody is logged in, or the login has ended during this request."
                    + " The password was not changed by it.")
    @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED: too many wrong current passwords, or the server is busy.",
            headers =
                    @Header(
                            name = "Retry-After",
                            description = "Seconds to wait.",
                            schema = @Schema(type = "integer", minimum = "1")))
    @PutMapping(path = "/api/v1/me/password", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(
            @Valid @RequestBody PasswordChangeRequest passwords,
            @Parameter(hidden = true) CurrentUser user,
            HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {
        int version = profile.changePassword(user, passwords.currentPassword(), passwords.newPassword());
        // The annotation sets it only after this method, and renew() sends the answer.
        response.setStatus(HttpStatus.NO_CONTENT.value());
        session.renew(version, request, response);
    }
}
