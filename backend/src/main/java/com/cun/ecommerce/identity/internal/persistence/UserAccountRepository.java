package com.cun.ecommerce.identity.internal.persistence;

import com.cun.ecommerce.identity.internal.domain.UserAccount;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * Has only what is needed. JpaRepository would add methods that delete or list all accounts; the database refuses the
 * first, and nobody should call the second. There is no save() either: for an account that was loaded earlier, it copies all
 * old values over the current ones. To change an account, write a
 * statement that names the changed columns, such as {@link #rename}.
 */
public interface UserAccountRepository extends Repository<UserAccount, UUID>, AccountInsertion {

    /** Loads the roles in the same query. */
    @EntityGraph(attributePaths = "roles")
    Optional<UserAccount> findById(UUID id);

    /** Expects the normal form of the address. Loads the roles in the same query. */
    @EntityGraph(attributePaths = "roles")
    Optional<UserAccount> findByEmail(String normalizedEmail);

    /** Writes nothing else, so it cannot undo a change of the password, status or version at the same time. */
    @Modifying
    @Transactional
    @Query(
            nativeQuery = true,
            value = "UPDATE user_account SET display_name = :name, updated_at = now() WHERE id = :id")
    void rename(@Param("id") UUID id, @Param("name") String displayName);
}
