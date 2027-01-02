package com.cun.ecommerce.seller.internal.web;

import com.cun.ecommerce.common.PlainText;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Everything else about a shop is decided by the server. A client can send it, but nothing reads it. */
record ShopApplicationRequest(
        @Schema(
                description = "3 to 60 characters (Unicode code points) after NFC and without spaces at the ends.",
                example = "Tiệm May An")
        @NotNull(message = "is required")
        @Pattern(regexp = NAME, message = "must have 3 to 60 characters and no control characters")
        String name,

        @Schema(
                description =
                        "Up to 1000 characters, counted like the name. Plain text with line breaks. May be empty.",
                example = "Quần áo may đo.")
        @NotNull(message = "is required")
        @Pattern(
                regexp = DESCRIPTION,
                message = "must have at most 1000 characters and no control characters except line breaks")
        String description) {

    static final String NAME = "^[^\\p{Cc}\\p{Cs}]{3,60}$";
    /** The control characters without the line feed. */
    static final String DESCRIPTION = "^[^\\x00-\\x09\\x0B-\\x1F\\x7F-\\x9F\\p{Cs}]{0,1000}$";

    ShopApplicationRequest {
        name = PlainText.normalized(name);
        description = PlainText.normalized(description);
    }

    @Override
    public String toString() {
        return "ShopApplicationRequest[]";
    }
}
