package com.cun.ecommerce.identity.internal.web;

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
        @Pattern(regexp = EMAIL, message = "must be an email address")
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
        @Pattern(regexp = NAME, message = "must have 1 to 100 characters and no control characters")
        String displayName) {

    /** Printable ASCII with exactly one @. Whether the address exists, only an email could show. */
    static final String EMAIL = "^[!-?A-~]+@[!-?A-~]+$";
    /** Java and PostgreSQL both count code points here. A half surrogate cannot be stored. */
    static final String NAME = "^[^\\p{Cc}\\p{Cs}]{1,100}$";

    RegisterRequest {
        email = email == null ? null : lowerCase(email.strip());
        password = password == null ? null : PasswordPolicy.normalize(password);
        displayName = displayName == null ? null : withoutSpacesAtTheEnds(displayName);
    }

    /** Only A to Z. toLowerCase() also turns the Kelvin sign into "k", and another address would pass as this one. */
    private static String lowerCase(String text) {
        var result = new StringBuilder(text);
        for (int i = 0; i < result.length(); i++) {
            char letter = result.charAt(i);
            if (letter >= 'A' && letter <= 'Z') {
                result.setCharAt(i, (char) (letter + ('a' - 'A')));
            }
        }
        return result.toString();
    }

    /** strip() leaves some spaces of Unicode. No regular expression: it would need very long for many spaces in the middle. */
    private static String withoutSpacesAtTheEnds(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isSpace(text.charAt(start))) {
            start++;
        }
        while (end > start && isSpace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean isSpace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character);
    }

    /** A record would print the password. */
    @Override
    public String toString() {
        return "RegisterRequest[]";
    }
}
