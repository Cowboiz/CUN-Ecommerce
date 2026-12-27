package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.EmailAddress;
import com.cun.ecommerce.identity.internal.application.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.AccessMode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Values are brought into their normal form first. The rules for new passwords do not apply: whoever has an older, shorter
 * one must be able to log in.
 */
record LoginRequest(
        @Schema(description = "In any letter case.", example = "an@example.com")
        @NotNull(message = "is required")
        @Size(min = 3, max = 254, message = "must have 3 to 254 characters")
        @Pattern(regexp = EmailAddress.PATTERN, message = "must be an email address")
        String email,

        @Schema(
                description = "At most 72 bytes in UTF-8 after NFC. Never trimmed.",
                accessMode = AccessMode.WRITE_ONLY,
                minLength = 1,
                maxLength = PasswordPolicy.MAX_BYTES,
                format = "password")
        @NotNull(message = "is required")
        @PossiblePassword
        String password) {

    LoginRequest {
        email = email == null ? null : EmailAddress.normalize(email);
        password = password == null ? null : PasswordPolicy.normalize(password);
    }

    /** A record would print the password. */
    @Override
    public String toString() {
        return "LoginRequest[]";
    }
}
