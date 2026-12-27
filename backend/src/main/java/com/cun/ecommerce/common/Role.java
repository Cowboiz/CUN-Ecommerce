package com.cun.ecommerce.common;

/**
 * What a user may do in general. The roles are independent: an ADMIN is not also a SELLER, and one user can have several. The
 * module identity stores who has which; here are only the names, because rules and audit entries need them too.
 *
 * <p>The names are stored. A new or renamed value also needs a migration.
 */
public enum Role {
    CUSTOMER,
    SELLER,
    ADMIN
}
