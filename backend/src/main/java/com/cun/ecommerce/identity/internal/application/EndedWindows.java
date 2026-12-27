package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.LoggableException;
import com.cun.ecommerce.identity.internal.persistence.AttemptCounter;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/** Deletes counters that no longer count, in parts, so that no statement runs for long. */
@Component
class EndedWindows {

    private static final int DELETED_AT_ONCE = 1_000;
    private static final int DELETIONS_PER_RUN = 100;

    private static final Logger log = LoggerFactory.getLogger(EndedWindows.class);

    private final AttemptCounter counter;

    EndedWindows(AttemptCounter counter) {
        this.counter = counter;
    }

    void delete(String scope, Duration window) {
        try {
            int run = 0;
            while (run < DELETIONS_PER_RUN && counter.deleteEnded(scope, window, DELETED_AT_ONCE) == DELETED_AT_ONCE) {
                run++;
            }
        } catch (DataAccessException error) {
            // The next run tries again. Spring would log the exception with its messages.
            log.warn("Ended windows were not deleted", LoggableException.of(error));
        }
    }
}
