package com.cun.ecommerce.common;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * A copy of an exception that is safe to log. It keeps the classes, stack frames, causes and suppressed exceptions, which
 * come from the code. It leaves out every message, because messages can contain SQL, input, tokens or personal data, and
 * nothing in an exception tells whether they do.
 */
public final class LoggableException extends Exception {

    private LoggableException(String description, StackTraceElement[] frames) {
        super(description);
        setStackTrace(frames);
    }

    public static LoggableException of(Throwable error) {
        return copy(error, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    private static LoggableException copy(Throwable error, Set<Throwable> seen) {
        // An exception can be its own cause through another one.
        if (!seen.add(error)) {
            return new LoggableException(error.getClass().getName() + " (already shown)", new StackTraceElement[0]);
        }
        var copy = new LoggableException(describe(error), error.getStackTrace());
        if (error.getCause() != null) {
            copy.initCause(copy(error.getCause(), seen));
        }
        for (var suppressed : error.getSuppressed()) {
            copy.addSuppressed(copy(suppressed, seen));
        }
        return copy;
    }

    private static String describe(Throwable error) {
        var name = error.getClass().getName();
        // A code from the SQL standard, such as 23505 for a duplicate. Checked, because a driver may return anything.
        if (error instanceof SQLException sql
                && sql.getSQLState() != null
                && sql.getSQLState().matches("[0-9A-Z]{5}")) {
            return name + " (SQLState " + sql.getSQLState() + ")";
        }
        return name;
    }
}
