package com.cun.ecommerce.identity.internal.persistence;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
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

    /** One attempt that was counted. The start tells its window from a later one with the same key. */
    public record Reservation(String scope, byte[] keyHash, OffsetDateTime windowStart) {}

    /**
     * Counts one attempt if there is one left, otherwise changes nothing. Unlike with {@link #add}, the number is then exactly
     * that of the granted attempts, so one can be given back.
     */
    public Optional<Reservation> reserve(String scope, byte[] keyHash, int limit, Duration window) {
        return sql.sql("""
                        INSERT INTO auth_throttle AS counter (scope, key_hash, window_start, attempts)
                        VALUES (:scope, :key, now(), 1)
                        ON CONFLICT (scope, key_hash) DO UPDATE SET
                            window_start = CASE WHEN counter.window_start <= now() - make_interval(secs => :window)
                                THEN now() ELSE counter.window_start END,
                            attempts = CASE WHEN counter.window_start <= now() - make_interval(secs => :window)
                                THEN 1 ELSE counter.attempts + 1 END
                        WHERE counter.window_start <= now() - make_interval(secs => :window) OR counter.attempts < :limit
                        RETURNING window_start""")
                .param("scope", scope)
                .param("key", keyHash)
                .param("limit", limit)
                .param("window", window.toSeconds())
                .query((row, number) ->
                        new Reservation(scope, keyHash, row.getObject("window_start", OffsetDateTime.class)))
                .optional();
    }

    /** Zero or less if the window has ended meanwhile. */
    public Duration untilWindowEnds(String scope, byte[] keyHash, Duration window) {
        return sql.sql("""
                        SELECT ceil(extract(epoch FROM window_start - now()) + :window)::bigint FROM auth_throttle
                         WHERE scope = :scope AND key_hash = :key""")
                .param("scope", scope)
                .param("key", keyHash)
                .param("window", window.toSeconds())
                .query(Long.class)
                .optional()
                .map(Duration::ofSeconds)
                .orElse(Duration.ZERO);
    }

    /**
     * Uncounts one attempt, but only in its own window. The row disappears with the last one, because the table has no zero.
     * MERGE decides between the two again when it had to wait for another request; two statements could miss a change.
     */
    public void giveBack(Reservation attempt) {
        sql.sql("""
                        MERGE INTO auth_throttle AS counter
                        USING (SELECT CAST(:scope AS text) AS scope, CAST(:key AS bytea) AS key_hash,
                                      CAST(:start AS timestamptz) AS window_start) AS mine
                           ON counter.scope = mine.scope AND counter.key_hash = mine.key_hash
                              AND counter.window_start = mine.window_start
                        WHEN MATCHED AND counter.attempts > 1 THEN UPDATE SET attempts = counter.attempts - 1
                        WHEN MATCHED THEN DELETE""")
                .param("scope", attempt.scope())
                .param("key", attempt.keyHash())
                .param("start", attempt.windowStart())
                .update();
    }

    /** Deletes the whole counter, if it still counts the window of this attempt. */
    public void forget(Reservation attempt) {
        sql.sql("DELETE FROM auth_throttle WHERE scope = :scope AND key_hash = :key AND window_start = :start")
                .param("scope", attempt.scope())
                .param("key", attempt.keyHash())
                .param("start", attempt.windowStart())
                .update();
    }

    /** Deletes the counter, whichever window it counts. */
    public void delete(String scope, byte[] keyHash) {
        sql.sql("DELETE FROM auth_throttle WHERE scope = :scope AND key_hash = :key")
                .param("scope", scope)
                .param("key", keyHash)
                .update();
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
