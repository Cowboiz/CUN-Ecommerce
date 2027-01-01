package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.Role;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.AuthenticatedPrincipal;

/**
 * What the owner of an account may see of it. Also who is logged in, for the length of one request.
 *
 * @param roles the rights of this session, which can be fewer than the roles of the account
 */
public record AccountDetails(UUID id, String email, String displayName, Set<Role> roles)
        implements AuthenticatedPrincipal {

    /**
     * The only place that decides which roles a session has. SELLER counts only with the grant of the login that started the
     * session. Everything else, also no grant at all, is a customer.
     */
    static AccountDetails of(UserAccount account, UUID sellerGrant) {
        var roles = EnumSet.noneOf(Role.class);
        roles.addAll(account.getRoles());
        if (sellerGrant == null || !sellerGrant.equals(account.getSellerGrant())) {
            roles.remove(Role.SELLER);
        }
        return new AccountDetails(account.getId(), account.getEmail(), account.getDisplayName(), Set.copyOf(roles));
    }

    @Override
    public String getName() {
        return id.toString();
    }

    /** Only the ID: this text ends up in logs. */
    @Override
    public String toString() {
        return "AccountDetails[" + id + "]";
    }
}
