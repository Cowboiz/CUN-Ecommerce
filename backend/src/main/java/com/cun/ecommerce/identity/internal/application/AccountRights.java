package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.common.Role;
import com.cun.ecommerce.identity.IdentityApi;
import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import com.cun.ecommerce.identity.internal.persistence.AccountSecurity;
import com.cun.ecommerce.identity.internal.persistence.AccountSecurity.Locked;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Each row is locked once, in the strongest mode that the transaction needs. Never weaker first: two of these would block each other. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
class AccountRights implements IdentityApi {

    private final AccountSecurity security;

    AccountRights(AccountSecurity security) {
        this.security = security;
    }

    @Override
    public void requireCustomer(CurrentUser user) {
        require(user, security.lockShared(user.accountId()), Role.CUSTOMER);
    }

    @Override
    public void requireSeller(CurrentUser user) {
        require(user, security.lockShared(user.accountId()), Role.SELLER);
    }

    @Override
    public void requireAdmin(CurrentUser user) {
        require(user, security.lockShared(user.accountId()), Role.ADMIN);
    }

    @Override
    public boolean lockForGrant(CurrentUser admin, UUID ownerId) {
        int order = compareLikePostgres(admin.accountId(), ownerId);
        if (order == 0) {
            throw new IllegalArgumentException("Nobody grants a role to their own account");
        }
        Optional<Locked> adminAccount;
        Optional<Locked> owner;
        // Lower ID first, so two admins who decide about each other do not wait in a circle.
        if (order < 0) {
            adminAccount = security.lockShared(admin.accountId());
            owner = security.lock(ownerId);
        } else {
            owner = security.lock(ownerId);
            adminAccount = security.lockShared(admin.accountId());
        }
        require(admin, adminAccount, Role.ADMIN);
        if (!isActive(owner)) {
            return false;
        }
        TransactionSynchronizationManager.registerSynchronization(new LockedForGrant(ownerId));
        return true;
    }

    @Override
    public void grantSeller(UUID ownerId) {
        if (!TransactionSynchronizationManager.getSynchronizations().contains(new LockedForGrant(ownerId))) {
            throw new IllegalStateException("The account was not locked for this by the same transaction");
        }
        security.addSellerRole(ownerId);
    }

    @Override
    public Map<UUID, String> displayNames(Set<UUID> accountIds) {
        return accountIds.isEmpty() ? Map.of() : security.displayNames(accountIds);
    }

    /** With the account locked, its roles cannot change either: every change of a role locks the account first. */
    private void require(CurrentUser user, Optional<Locked> account, Role role) {
        if (!isActive(account) || account.get().securityVersion() != user.securityVersion()) {
            throw new LoginEndedException();
        }
        var grant = security.grantOf(user.accountId(), role);
        if (grant.isEmpty() || role == Role.SELLER && !grant.get().equals(user.sellerGrant())) {
            throw new AccessDeniedException("The session does not have the role " + role);
        }
    }

    private static boolean isActive(Optional<Locked> account) {
        return account.filter(it -> it.status() == AccountStatus.ACTIVE).isPresent();
    }

    /** PostgreSQL compares the 16 bytes without a sign. {@link UUID#compareTo} does not. */
    static int compareLikePostgres(UUID first, UUID second) {
        int high = Long.compareUnsigned(first.getMostSignificantBits(), second.getMostSignificantBits());
        return high != 0
                ? high
                : Long.compareUnsigned(first.getLeastSignificantBits(), second.getLeastSignificantBits());
    }

    /** Belongs to one transaction and is forgotten with it, as the lock is. */
    private record LockedForGrant(UUID accountId) implements TransactionSynchronization {}
}
