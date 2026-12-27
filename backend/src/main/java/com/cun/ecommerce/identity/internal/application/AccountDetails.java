package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.identity.internal.domain.Role;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.AuthenticatedPrincipal;

/** What the owner of an account may see of it. Also who is logged in, for the length of one request. */
public record AccountDetails(UUID id, String email, String displayName, Set<Role> roles)
        implements AuthenticatedPrincipal {

    static AccountDetails of(UserAccount account) {
        return new AccountDetails(account.getId(), account.getEmail(), account.getDisplayName(), account.getRoles());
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
