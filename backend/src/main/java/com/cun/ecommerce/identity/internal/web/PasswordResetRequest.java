package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.EmailAddress;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Brings the address into its normal form first. */
record PasswordResetRequest(
        @Schema(description = "In any letter case.", example = "an@example.com")
        @NotNull(message = "is required")
        @Size(min = 3, max = 254, message = "must have 3 to 254 characters")
        @Pattern(regexp = EmailAddress.PATTERN, message = "must be an email address")
        String email) {

    PasswordResetRequest {
        email = email == null ? null : EmailAddress.normalize(email);
    }

    /** A record would print the address. */
    @Override
    public String toString() {
        return "PasswordResetRequest[]";
    }
}
