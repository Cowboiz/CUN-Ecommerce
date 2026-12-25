package com.cun.ecommerce.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class LoggableExceptionTests {

    private static final String SECRET = "sensitive-value";

    @Test
    void keepsClassesAndFramesOfTheWholeTreeButNoMessage() {
        var cause = new IllegalArgumentException(SECRET, new SQLException(SECRET, "23505"));
        cause.addSuppressed(new UnsupportedOperationException(SECRET));
        var error = new IllegalStateException(SECRET, cause);

        var copy = LoggableException.of(error);

        assertThat(copy).hasMessage("java.lang.IllegalStateException");
        assertThat(copy.getStackTrace()).isEqualTo(error.getStackTrace()).isNotEmpty();
        assertThat(copy.getCause()).hasMessage("java.lang.IllegalArgumentException");
        assertThat(copy.getCause().getStackTrace()).isEqualTo(cause.getStackTrace());
        assertThat(copy.getCause().getCause()).hasMessage("java.sql.SQLException (SQLState 23505)");
        assertThat(copy.getCause().getSuppressed())
                .singleElement()
                .extracting(Throwable::getMessage)
                .isEqualTo("java.lang.UnsupportedOperationException");
        assertThat(printed(copy)).doesNotContain(SECRET);
    }

    /** Loggers may call any of these. */
    @Test
    void ignoresTextThatAnExceptionBuildsItself() {
        class Talkative extends RuntimeException {
            @Override
            public String getMessage() {
                return SECRET;
            }

            @Override
            public String getLocalizedMessage() {
                return SECRET;
            }

            @Override
            public String toString() {
                return SECRET;
            }
        }

        assertThat(printed(LoggableException.of(new Talkative())))
                .doesNotContain(SECRET)
                .contains("Talkative");
    }

    @Test
    void ignoresAnSqlStateThatIsNotACode() {
        assertThat(LoggableException.of(new SQLException("", SECRET))).hasMessage("java.sql.SQLException");
        assertThat(LoggableException.of(new SQLException(""))).hasMessage("java.sql.SQLException");
    }

    @Test
    void endsWhenExceptionsCauseEachOther() {
        var first = new IllegalStateException(SECRET);
        var second = new IllegalArgumentException(SECRET, first);
        first.initCause(second);

        assertThat(LoggableException.of(first).getCause().getCause())
                .hasMessage("java.lang.IllegalStateException (already shown)")
                .hasNoCause();
    }

    private static String printed(Throwable error) {
        var text = new StringWriter();
        error.printStackTrace(new PrintWriter(text));
        return text.toString();
    }
}
