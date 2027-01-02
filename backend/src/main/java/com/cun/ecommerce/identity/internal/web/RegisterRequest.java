package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.common.PlainText;
import com.cun.ecommerce.identity.internal.application.EmailAddress;
import com.cun.ecommerce.identity.internal.application.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.AccessMode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Values are brought into their normal form first, so everything after this record sees only that. There is no field for a
 * role, status or ID. The client can send them, but nothing reads them.
 */
@AcceptablePassword
record RegisterRequest(
        @Schema(
                description = "Spaces at the ends are removed and letters become lower case.",
                example = "an@example.com")
        @NotNull(message = "is required")
        @Size(min = 3, max = 254, message = "must have 3 to 254 characters")
        @Pattern(regexp = EmailAddress.PATTERN, message = "must be an email address")
        String email,

        @Schema(
                description = "At least 15 characters (Unicode code points after NFC) and at most 72 bytes in UTF-8."
                        + " Must not be a common password or the email address. Never trimmed.",
                accessMode = AccessMode.WRITE_ONLY,
                minLength = PasswordPolicy.MIN_CHARACTERS,
                maxLength = PasswordPolicy.MAX_BYTES,
                format = "password")
        @NotNull(message = "is required")
        String password,

        @Schema(description = "1 to 100 characters after spaces at the ends are removed.", example = "An")
        @NotNull(message = "is required")
        @Pattern(regexp = PlainText.UP_TO_100, message = PlainText.UP_TO_100_MESSAGE)
        String displayName) {

    RegisterRequest {
        email = email == null ? null : EmailAddress.normalize(email);
        password = password == null ? null : PasswordPolicy.normalize(password);
        displayName = PlainText.withoutSpacesAtTheEnds(displayName);
    }

    /** A record would print the password. */
    @Override
    public String toString() {
        return "RegisterRequest[]";
    }
}
