package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.domain.Address;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

@Schema(name = "Address")
record AddressResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String recipient,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Only digits, beginning with 0.")
        String phone,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String province,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String ward,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String street,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @JsonProperty("isDefault")
        boolean isDefault) {

    /** An object and not a plain list, so that fields can be added later. */
    @Schema(name = "AddressList")
    record Items(
            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    description = "The default first, then the newest. At most 20.")
            List<AddressResponse> items) {}

    static AddressResponse of(Address address) {
        var content = address.content();
        return new AddressResponse(
                address.id(),
                content.recipient(),
                content.phone(),
                content.province(),
                content.ward(),
                content.street(),
                content.isDefault());
    }

    /** Only the ID. */
    @Override
    public String toString() {
        return "AddressResponse[" + id + "]";
    }
}
