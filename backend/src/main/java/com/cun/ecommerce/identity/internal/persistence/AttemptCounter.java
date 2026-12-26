package com.cun.ecommerce.identity.internal.persistence;

import java.time.Duration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The table auth_throttle. A window begins with the first attempt and has a fixed length.
 *
 * <p>NEVER: called inside a transaction, the count would disappear with its rollback, and the row would stay locked until its
 * end. So this fails instead. Each statement commits by itself.
 */
@Repository
@Transactional(propagation = Propagation.NEVER)
public class AttemptCounter {

    private final JdbcClient sql;

    AttemptCounter(JdbcClient sql) {
        this.sql = sql;
    }

    /** @param attempts including this one; stops at one more than the limit */
    public record Count(int attempts, Duration untilWindowEnds) {}

    /**
     * Counts one attempt. One statement checks the window, counts and answers. PostgreSQL locks the row meanwhile, so
     * parallel attempts get different numbers. An attempt over the limit changes nothing, so it does not extend the window.
     */
    public Count add(String scope, byte[] keyHash, int limit, Duration window) {
        return sql.sql("""
                        INSERT INTO auth_throttle AS counter (scope, key_hash, window_start, attempts)
                        VALUES (:scope, :key, now(), 1)
                        ON CONFLICT (scope, key_hash) DO UPDATE SET
                            window_start = CASE WHEN counter.window_start <= now() - make_interval(secs => :window)
                                THEN now() ELSE counter.window_start END,
                            attempts = CASE WHEN counter.window_start <= now() - make_interval(secs => :window)
                                THEN 1 ELSE least(counter.attempts, :limit) + 1 END
                        RETURNING attempts,
                            ceil(extract(epoch FROM window_start - now()) + :window)::bigint AS seconds""")
                .param("scope", scope)
                .param("key", keyHash)
                .param("limit", limit)
                .param("window", window.toSeconds())
                .query((row, number) -> new Count(row.getInt("attempts"), Duration.ofSeconds(row.getLong("seconds"))))
                .single();
    }

    /** Deletes at most the given number of ended windows and returns how many. Leaves out rows that are in use right now. */
    public int deleteEnded(String scope, Duration window, int atMost) {
        return sql.sql("""
                        DELETE FROM auth_throttle WHERE (scope, key_hash) IN (
                            SELECT scope, key_hash FROM auth_throttle
                            WHERE scope = :scope AND window_start <= now() - make_interval(secs => :window)
                            LIMIT :atMost FOR UPDATE SKIP LOCKED)""")
                .param("scope", scope)
                .param("window", window.toSeconds())
                .param("atMost", atMost)
                .update();
    }
}
