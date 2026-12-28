package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.AccessMode;
import jakarta.validation.constraints.NotNull;

/** PasswordResetService checks both values, because the rules for the password also need the account behind the token. */
record NewPasswordRequest(
        @Schema(
                description =
                        "The part after `#token=` in the link. Any text that is no valid token gives RESET_LINK_INVALID.",
                accessMode = AccessMode.WRITE_ONLY)
        @NotNull(message = "is required")
        String token,

        @Schema(
                description = "The same rules as at the registration.",
                accessMode = AccessMode.WRITE_ONLY,
                minLength = PasswordPolicy.MIN_CHARACTERS,
                maxLength = PasswordPolicy.MAX_BYTES,
                format = "password")
        @NotNull(message = "is required")
        String newPassword) {

    NewPasswordRequest {
        newPassword = newPassword == null ? null : PasswordPolicy.normalize(newPassword);
    }

    /** A record would print both secrets. */
    @Override
    public String toString() {
        return "NewPasswordRequest[]";
    }
}
