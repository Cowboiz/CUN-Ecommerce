package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.common.PlainText;
import com.cun.ecommerce.identity.internal.domain.Address;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Values are brought into their normal form first. There is no field for the owner: it is always the account of the session.
 */
record AddressRequest(
        @Schema(example = "Nguyễn Văn An")
        @NotNull(message = "is required")
        @Pattern(regexp = PlainText.UP_TO_100, message = PlainText.UP_TO_100_MESSAGE)
        String recipient,

        @Schema(
                description =
                        "A Vietnamese number. Spaces and dots are removed, and +84 becomes 0."
                                + " Then 10 digits for a mobile (03, 05, 07, 08, 09) or 11 for a fixed line (02). The pattern is that of the result.",
                example = "0912345678")
        @NotNull(message = "is required")
        @Pattern(regexp = PHONE, message = "must be a Vietnamese phone number")
        String phone,

        @Schema(description = "Tỉnh or Thành phố.", example = "Thành phố Hồ Chí Minh")
        @NotNull(message = "is required")
        @Pattern(regexp = PlainText.UP_TO_100, message = PlainText.UP_TO_100_MESSAGE)
        String province,

        @Schema(description = "Xã, Phường or Đặc khu.", example = "Phường Sài Gòn")
        @NotNull(message = "is required")
        @Pattern(regexp = PlainText.UP_TO_100, message = PlainText.UP_TO_100_MESSAGE)
        String ward,

        @Schema(description = "House number, street, hamlet.", example = "1 Lê Lợi")
        @NotNull(message = "is required")
        @Pattern(regexp = PlainText.UP_TO_200, message = PlainText.UP_TO_200_MESSAGE)
        String street,

        @Schema(description = "False if missing. The first address is the default in any case.")
        @JsonProperty("isDefault")
        Boolean isDefault) {

    /** The same as in the table. */
    static final String PHONE = "^0([35789][0-9]{8}|2[0-9]{9})$";

    AddressRequest {
        recipient = PlainText.withoutSpacesAtTheEnds(recipient);
        phone = phone == null ? null : phone.replaceAll("[\\p{Zs}.]", "").replaceFirst("^\\+84", "0");
        province = PlainText.withoutSpacesAtTheEnds(province);
        ward = PlainText.withoutSpacesAtTheEnds(ward);
        street = PlainText.withoutSpacesAtTheEnds(street);
        isDefault = isDefault != null && isDefault;
    }

    Address.Content content() {
        return new Address.Content(recipient, phone, province, ward, street, isDefault);
    }

    /** A record would print where somebody lives. */
    @Override
    public String toString() {
        return "AddressRequest[]";
    }
}
