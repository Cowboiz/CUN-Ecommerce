package com.cun.ecommerce.config;

import java.util.Objects;
import org.springframework.http.HttpMethod;

/**
 * Who may call one endpoint. Only the first of two questions: whether a record belongs to the caller is decided in the query
 * of its module.
 *
 * @param path exactly as in the controller, such as /api/v1/orders/{id}
 */
record EndpointRule(HttpMethod method, String path, Access access) {

    /** SELLER and ADMIN do not include each other. LOGIN is for everybody with an account, whatever the roles. */
    enum Access {
        PUBLIC,
        LOGIN,
        CUSTOMER,
        SELLER,
        ADMIN
    }

    EndpointRule {
        Objects.requireNonNull(method);
        Objects.requireNonNull(access);
        if (!path.startsWith("/") || path.contains("*") || path.contains("?")) {
            // A wildcard would also open endpoints that somebody adds later without thinking about access.
            throw new IllegalArgumentException("Not the path of one endpoint: " + path);
        }
    }
}
