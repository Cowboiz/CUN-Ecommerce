package com.cun.ecommerce.identity.internal.persistence;

import com.cun.ecommerce.identity.internal.domain.UserAccount;

/** Part of {@link UserAccountRepository} that Spring Data does not offer. */
public interface AccountInsertion {

    /** Stores a new account, which has its ID afterwards. Refuses an account that was loaded or stored before. */
    void insert(UserAccount account);
}
