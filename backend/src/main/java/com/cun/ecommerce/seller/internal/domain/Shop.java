package com.cun.ecommerce.seller.internal.domain;

import java.util.UUID;

/**
 * @param decisionReason the last reason of an admin. Null while an application waits.
 * @param proposedName null if no other name was proposed. Then nameReview is null too.
 * @param reviewRevision counts what an admin has to look at: each application and each proposed name
 */
public record Shop(
        UUID id,
        String slug,
        String name,
        String description,
        ShopStatus status,
        String decisionReason,
        String proposedName,
        NameReview nameReview,
        String nameReviewReason,
        int reviewRevision,
        long version) {

    /** Without what somebody has typed: this text ends up in logs. */
    @Override
    public String toString() {
        return "Shop[" + id + "]";
    }
}
