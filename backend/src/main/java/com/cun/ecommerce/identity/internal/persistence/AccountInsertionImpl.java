package com.cun.ecommerce.identity.internal.persistence;

import com.cun.ecommerce.identity.internal.domain.UserAccount;
import jakarta.persistence.EntityManager;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data finds this class by its name. */
class AccountInsertionImpl implements AccountInsertion {

    private final EntityManager entityManager;

    AccountInsertionImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public void insert(UserAccount account) {
        entityManager.persist(account);
    }
}
