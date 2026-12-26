package com.cun.ecommerce.identity.internal.persistence;

import com.cun.ecommerce.identity.internal.domain.UserAccount;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

/**
 * Has only what is needed. JpaRepository would add methods that delete or list all accounts; the database refuses the
 * first, and nobody should call the second.
 */
public interface UserAccountRepository extends Repository<UserAccount, UUID> {

    UserAccount save(UserAccount account);

    /** Loads the roles in the same query. */
    @EntityGraph(attributePaths = "roles")
    Optional<UserAccount> findById(UUID id);

    /** Expects the normal form of the address. Loads the roles in the same query. */
    @EntityGraph(attributePaths = "roles")
    Optional<UserAccount> findByEmail(String normalizedEmail);
}
