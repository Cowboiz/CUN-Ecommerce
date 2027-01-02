package com.cun.ecommerce.identity;

import com.cun.ecommerce.common.CurrentUser;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What other modules may ask about accounts. Always inside the transaction of the caller, because an answer without a lock could
 * be old before it is used.
 *
 * <p>Each {@code require} method reads the database and keeps the account as it is until the transaction ends: whatever ends its
 * sessions or changes its roles has to wait. Call it once, before any other lock (order of locks: docs/M3_PLAN.md, section 10).
 * It refuses with an AuthenticationException (401) if the account is not active or the login has ended, and with an
 * AccessDeniedException (403) if the session does not have the role. Both undo the transaction.
 */
public interface IdentityApi {

    void requireCustomer(CurrentUser user);

    /** Says nothing about the shop: whether it is active and whose it is, is known by the module seller. */
    void requireSeller(CurrentUser user);

    void requireAdmin(CurrentUser user);

    /**
     * Instead of {@link #requireAdmin}, when the owner of a shop is to become a seller: locks both accounts, each at once in the
     * mode that the whole transaction needs. Call it before the shop is locked.
     *
     * @return false if the owner does not exist or is not active
     * @throws IllegalArgumentException if both are the same account. The caller answers that case before (E12).
     */
    boolean lockForGrant(CurrentUser admin, UUID ownerId);

    /**
     * Gives the role SELLER with a new grant. Open sessions stay what they are: only the next login sees it.
     *
     * @throws IllegalStateException unless {@link #lockForGrant} has returned true for this account in the same transaction
     */
    void grantSeller(UUID ownerId);

    /** Unknown accounts are missing in the answer. */
    Map<UUID, String> displayNames(Set<UUID> accountIds);
}
