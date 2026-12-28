package com.cun.ecommerce.identity.internal.persistence;

import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes of an account that end its sessions (rules V1 and V2 in docs/M2_PLAN.md). Only inside a transaction that has locked
 * the account first, otherwise the checks before the change prove nothing.
 */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class AccountSecurity {

    /** Any fixed number. Only this lock uses it. */
    private static final long FIRST_ADMIN_LOCK = 4_201_605_001L;

    private final JdbcClient sql;

    AccountSecurity(JdbcClient sql) {
        this.sql = sql;
    }

    public record Locked(AccountStatus status, int securityVersion) {}

    /**
     * Waits for every other change of this account and returns the values after it. NO KEY: a row that refers to the account,
     * such as a new link, does not have to wait.
     */
    public Optional<Locked> lock(UUID accountId) {
        return sql.sql("SELECT status, security_version FROM user_account WHERE id = :id FOR NO KEY UPDATE")
                .param("id", accountId)
                .query((row, number) ->
                        new Locked(AccountStatus.valueOf(row.getString("status")), row.getInt("security_version")))
                .optional();
    }

    public void setPassword(UUID accountId, String passwordHash) {
        sql.sql("""
                        UPDATE user_account
                           SET password_hash = :hash, security_version = security_version + 1, updated_at = now()
                         WHERE id = :id""").param("hash", passwordHash).param("id", accountId).update();
    }

    public void addAdminRole(UUID accountId) {
        sql.sql("INSERT INTO user_role (user_id, role) VALUES (:id, 'ADMIN')")
                .param("id", accountId)
                .update();
        sql.sql("UPDATE user_account SET security_version = security_version + 1, updated_at = now() WHERE id = :id")
                .param("id", accountId)
                .update();
    }

    /**
     * One command at a time, until the end of the transaction. There is no row to lock: the question is whether one is missing.
     */
    public void lockFirstAdmin() {
        sql.sql("SELECT pg_advisory_xact_lock(:lock)")
                .param("lock", FIRST_ADMIN_LOCK)
                .query((row, number) -> true)
                .single();
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    public boolean adminExists() {
        return sql.sql("SELECT EXISTS (SELECT FROM user_role WHERE role = 'ADMIN')")
                .query(Boolean.class)
                .single();
    }
}
