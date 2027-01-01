package com.cun.ecommerce.common;

import java.util.UUID;

/**
 * Who sends a request, as the session says. Controllers take it as a parameter, never from the client. An operation that must
 * not happen after a revocation gives it to IdentityApi, which asks the database again inside the transaction.
 *
 * @param sellerGrant the grant of the role SELLER that the session was created with. Null for everybody else. It proves nothing
 *     alone: it counts only while the database has the same one.
 */
public record CurrentUser(UUID accountId, int securityVersion, UUID sellerGrant) {

    /** Without the grant: this text ends up in logs. */
    @Override
    public String toString() {
        return "CurrentUser[" + accountId + "]";
    }
}
