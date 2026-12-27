package com.cun.ecommerce.identity.internal.persistence;

import com.cun.ecommerce.identity.internal.domain.UserAccount;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data finds this class by its name. */
class AccountInsertionImpl implements AccountInsertion {

    private final EntityManager entityManager;
    private final JdbcClient sql;

    AccountInsertionImpl(EntityManager entityManager, JdbcClient sql) {
        this.entityManager = entityManager;
        this.sql = sql;
    }

    @Override
    @Transactional
    public void insert(UserAccount account) {
        requireNew(account);
        entityManager.persist(account);
    }

    /**
     * SQL, because Hibernate can only insert and then report the duplicate as an error, which also ends the transaction. A
     * conflict with any other constraint is still an error. The database creates the ID, also version 7.
     */
    @Override
    @Transactional
    public Optional<UUID> insertIfEmailIsFree(UserAccount account) {
        requireNew(account);
        var id = sql.sql("""
                        INSERT INTO user_account (id, email, password_hash, display_name, status, security_version)
                        VALUES (uuidv7(), :email, :passwordHash, :displayName, :status, :securityVersion)
                        ON CONFLICT ON CONSTRAINT user_account_email_key DO NOTHING
                        RETURNING id""")
                .param("email", account.getEmail())
                .param("passwordHash", account.getPasswordHash())
                .param("displayName", account.getDisplayName())
                .param("status", account.getStatus().name())
                .param("securityVersion", account.getSecurityVersion())
                .query(UUID.class)
                .optional();
        id.ifPresent(user -> account.getRoles()
                .forEach(role -> sql.sql("INSERT INTO user_role (user_id, role) VALUES (:user, :role)")
                        .param("user", user)
                        .param("role", role.name())
                        .update()));
        return id;
    }

    /** persist() would accept a loaded account without a word, and save its changed fields. */
    private static void requireNew(UserAccount account) {
        if (account.getId() != null) {
            throw new IllegalArgumentException("Only a new account can be inserted, not " + account);
        }
    }
}
