package com.cun.ecommerce.identity.internal.persistence;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The table password_reset_token. It knows only hashes. Changes need the lock of the account ({@link AccountSecurity#lock}). */
@Repository
public class PasswordResetTokens {

    private final JdbcClient sql;

    PasswordResetTokens(JdbcClient sql) {
        this.sql = sql;
    }

    /** Whose link this is. */
    public record Owner(UUID accountId, String email) {}

    /** Cheap, and only a first look: the answer can be out of date at once. {@link #use} decides. */
    public Optional<Owner> ownerOfUsable(byte[] tokenHash) {
        return sql.sql("""
                        SELECT account.id, account.email
                          FROM password_reset_token token JOIN user_account account ON account.id = token.user_id
                         WHERE token.token_hash = :hash AND token.used_at IS NULL AND token.expires_at > now()
                           AND account.status = 'ACTIVE'""")
                .param("hash", tokenHash)
                .query((row, number) -> new Owner(row.getObject("id", UUID.class), row.getString("email")))
                .optional();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void add(UUID accountId, byte[] tokenHash, Duration validity) {
        sql.sql("""
                        INSERT INTO password_reset_token (user_id, token_hash, expires_at)
                        VALUES (:account, :hash, now() + make_interval(secs => :validity))""")
                .param("account", accountId)
                .param("hash", tokenHash)
                .param("validity", validity.toSeconds())
                .update();
    }

    /** True for exactly one caller. clock_timestamp(): now() is the start of the transaction, before it waited for the lock. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean use(UUID accountId, byte[] tokenHash) {
        return sql.sql("""
                        UPDATE password_reset_token SET used_at = clock_timestamp()
                         WHERE token_hash = :hash AND user_id = :account AND used_at IS NULL
                           AND expires_at > clock_timestamp()""").param("hash", tokenHash).param("account", accountId).update() == 1;
    }

    /** Every link of the account that is not used yet stops working. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void endAll(UUID accountId) {
        sql.sql("DELETE FROM password_reset_token WHERE user_id = :account AND used_at IS NULL")
                .param("account", accountId)
                .update();
    }

    /** Used or not. Leaves out rows that are in use right now. */
    public int deleteExpired() {
        return sql.sql("""
                        DELETE FROM password_reset_token WHERE id IN (
                            SELECT id FROM password_reset_token WHERE expires_at <= now() FOR UPDATE SKIP LOCKED)""").update();
    }
}
