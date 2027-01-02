package com.cun.ecommerce.seller.internal.domain;

/** The state of a proposed name. An approved one becomes the name, so it has no state. */
public enum NameReview {
    PENDING,
    REJECTED
}
