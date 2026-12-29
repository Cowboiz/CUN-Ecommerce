package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.AccessMode;
import jakarta.validation.constraints.NotNull;

/**
 * The rules for new passwords do not apply to the current one: whoever has an older, shorter one must be able to change it. The
 * service checks the new one, because its rules also need the email address.
 */
record PasswordChangeRequest(
        @Schema(
                description = "At most 72 bytes in UTF-8 after NFC. Never trimmed.",
                accessMode = AccessMode.WRITE_ONLY,
                minLength = 1,
                maxLength = PasswordPolicy.MAX_BYTES,
                format = "password")
        @NotNull(message = "is required")
        @PossiblePassword
        String currentPassword,

        @Schema(
                description = "The same rules as at the registration.",
                accessMode = AccessMode.WRITE_ONLY,
                minLength = PasswordPolicy.MIN_CHARACTERS,
                maxLength = PasswordPolicy.MAX_BYTES,
                format = "password")
        @NotNull(message = "is required")
        String newPassword) {

    PasswordChangeRequest {
        currentPassword = currentPassword == null ? null : PasswordPolicy.normalize(currentPassword);
        newPassword = newPassword == null ? null : PasswordPolicy.normalize(newPassword);
    }

    /** A record would print both passwords. */
    @Override
    public String toString() {
        return "PasswordChangeRequest[]";
    }
}
