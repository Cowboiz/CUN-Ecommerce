package com.cun.ecommerce.identity.internal.persistence;

import com.cun.ecommerce.common.Role;
import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Locks of an account, and its changes that end sessions or give a role (rules V1 and V2 in docs/M2_PLAN.md). Only inside a transaction that has locked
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
        return lock(accountId, "FOR NO KEY UPDATE");
    }

    /**
     * For an operation that depends on the account but does not change it: several may run together, and every change waits for
     * them. Never {@link #lock} the same account afterwards.
     */
    public Optional<Locked> lockShared(UUID accountId) {
        return lock(accountId, "FOR SHARE");
    }

    private Optional<Locked> lock(UUID accountId, String mode) {
        return sql.sql("SELECT status, security_version FROM user_account WHERE id = :id " + mode)
                .param("id", accountId)
                .query((row, number) ->
                        new Locked(AccountStatus.valueOf(row.getString("status")), row.getInt("security_version")))
                .optional();
    }

    /** Locks the account. True if it is active and nothing has ended its sessions since the given version. */
    public boolean lockIfUnchanged(UUID accountId, int securityVersion) {
        return lock(accountId)
                .filter(account -> account.status() == AccountStatus.ACTIVE)
                .filter(account -> account.securityVersion() == securityVersion)
                .isPresent();
    }

    /** Returns the new security version, which belongs to exactly this change. */
    public int setPassword(UUID accountId, String passwordHash) {
        return sql.sql("""
                        UPDATE user_account
                           SET password_hash = :hash, security_version = security_version + 1, updated_at = now()
                         WHERE id = :id
                        RETURNING security_version""")
                .param("hash", passwordHash)
                .param("id", accountId)
                .query(Integer.class)
                .single();
    }

    /** The identity of this granted role, or empty if the account does not have it. */
    public Optional<UUID> grantOf(UUID accountId, Role role) {
        return sql.sql("SELECT grant_id FROM user_role WHERE user_id = :id AND role = :role")
                .param("id", accountId)
                .param("role", role.name())
                .query(UUID.class)
                .optional();
    }

    /** No new security version: nobody is logged out for opening a shop. PostgreSQL makes the grant. */
    public void addSellerRole(UUID accountId) {
        sql.sql("INSERT INTO user_role (user_id, role) VALUES (:id, 'SELLER')")
                .param("id", accountId)
                .update();
    }

    public Map<UUID, String> displayNames(Set<UUID> accountIds) {
        return sql
                .sql("SELECT id, display_name FROM user_account WHERE id IN (:ids)")
                .param("ids", accountIds)
                .query((row, number) -> Map.entry(row.getObject("id", UUID.class), row.getString("display_name")))
                .list()
                .stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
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
