package com.cun.ecommerce.seller.internal.web;

import com.cun.ecommerce.seller.internal.domain.NameReview;
import com.cun.ecommerce.seller.internal.domain.Shop;
import com.cun.ecommerce.seller.internal.domain.ShopStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** What the owner may see. Never who an admin was. */
@Schema(name = "OwnShop")
@JsonInclude(JsonInclude.Include.NON_NULL)
record OwnShopResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description =
                        "For the address of the public page, which exists only while the shop is ACTIVE. Never changes.")
        String slug,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String description,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ShopStatus status,

        @Schema(description = "The last reason of an admin. Missing while an application waits.")
        String decisionReason,

        @Schema(description = "Another name that is not public. Missing if there is none.")
        String proposedName,

        @Schema(description = "Present together with `proposedName`.")
        NameReview nameReview,

        @Schema(description = "Only if the proposed name was rejected.")
        String nameReviewReason,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Counts the applications and proposed names. An admin decides about one of them.")
        int reviewRevision,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Counts every change of the shop.")
        long version) {

    static OwnShopResponse of(Shop shop) {
        return new OwnShopResponse(
                shop.name(),
                shop.slug(),
                shop.description(),
                shop.status(),
                shop.decisionReason(),
                shop.proposedName(),
                shop.nameReview(),
                shop.nameReviewReason(),
                shop.reviewRevision(),
                shop.version());
    }

    @Override
    public String toString() {
        return "OwnShopResponse[]";
    }
}
