package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.common.PlainText;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** The only value of an account that its owner changes directly. Everything else in the request has no effect. */
record ProfileRequest(
        @Schema(description = "1 to 100 characters after spaces at the ends are removed.", example = "An")
        @NotNull(message = "is required")
        @Pattern(regexp = PlainText.UP_TO_100, message = PlainText.UP_TO_100_MESSAGE)
        String displayName) {

    ProfileRequest {
        displayName = PlainText.withoutSpacesAtTheEnds(displayName);
    }

    @Override
    public String toString() {
        return "ProfileRequest[]";
    }
}
