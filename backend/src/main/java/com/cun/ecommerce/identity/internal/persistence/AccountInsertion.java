package com.cun.ecommerce.identity.internal.persistence;

import com.cun.ecommerce.identity.internal.domain.UserAccount;
import java.util.Optional;
import java.util.UUID;

/** Part of {@link UserAccountRepository} that Spring Data does not offer. Both refuse an account that has an ID already. */
public interface AccountInsertion {

    /** Stores a new account, which has its ID afterwards. A duplicate address is an exception. */
    void insert(UserAccount account);

    /**
     * Stores a new account with its roles, all or nothing, and returns its ID; the object itself gets none. Empty if the
     * address has an account already, also if another request creates it at the same moment. Everything else that the
     * database refuses is an exception.
     */
    Optional<UUID> insertIfEmailIsFree(UserAccount account);
}
