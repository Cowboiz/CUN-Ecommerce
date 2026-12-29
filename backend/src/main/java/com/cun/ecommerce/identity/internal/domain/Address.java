package com.cun.ecommerce.identity.internal.domain;

import java.util.UUID;

/** Where a customer wants parcels. */
public record Address(UUID id, Content content) {

    /** What the customer has typed, in its normal form. The rules for each value are constraints of the table (V7). */
    public record Content(
            String recipient, String phone, String province, String ward, String street, boolean isDefault) {

        /** Nothing: this text ends up in logs. */
        @Override
        public String toString() {
            return "Content[]";
        }
    }

    /** Only the ID: this text ends up in logs. */
    @Override
    public String toString() {
        return "Address[" + id + "]";
    }
}
