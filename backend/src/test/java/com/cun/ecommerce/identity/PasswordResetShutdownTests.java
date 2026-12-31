package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.Browser;
import com.cun.fixture.TestDatabase;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** A second application on the same database is stopped while it sends emails and more requests wait, or while it waits for a lock (ID-14). */
@Tag("database")
@ExtendWith(OutputCaptureExtension.class)
class PasswordResetShutdownTests extends PasswordResetTestBase {

    private static final int REQUESTS = 8;

    private static final String SUCCESS = "00000";
    /** SQLState of PostgreSQL for a refused NOWAIT. */
    private static final String LOCK_NOT_AVAILABLE = "55P03";

    private Set<Thread> before;
    private ConfigurableApplicationContext application;

    @BeforeEach
    void startSecondApplication() {
        before = workers();
        var arguments = Stream.concat(
                        TestDatabase.settings().entrySet().stream(),
                        // The timeout of the mail server stays as in production.
                        Map.of(
                                "server.port", "0",
                                "spring.mail.host", "localhost",
                                "spring.mail.port", "" + MAIL.port(),
                                "cun.identity.email.from", "CUN <no-reply@cun.test>",
                                "cun.identity.email.site", SITE)
                                .entrySet()
                                .stream())
                .map(setting -> "--" + setting.getKey() + "=" + setting.getValue())
                .toArray(String[]::new);
        application = new SpringApplicationBuilder(CunApplication.class).run(arguments);
    }

    @AfterEach
    void stopSecondApplication() {
        MAIL.release();
        application.close();
    }

    @Test
    void silentMailServerDoesNotKeepTheLineAlive(CapturedOutput output) throws Exception {
        MAIL.hold();
        var workers = twoSendAndTheOthersWait();
        var pool = application.getBean(HikariDataSource.class);

        var begin = System.nanoTime();
        application.close();

        assertThat(Duration.ofNanos(System.nanoTime() - begin)).isLessThan(Duration.ofSeconds(10));
        assertThat(pool.isClosed()).isTrue();
        assertEnd(workers);
        assertThat(MAIL.connections()).isEqualTo(2);
        assertThat(openLinks()).isEqualTo(2);
        // One line for each of the two emails, and none about a closed database.
        assertThat(output.getOut().lines().filter(line -> line.contains("Reset link not sent")))
                .hasSize(2);
        assertThat(output)
                .containsOnlyOnce("6 reset links not sent: the application is stopping")
                .doesNotContain("SQLTransientConnectionException", "has been closed");
    }

    @Test
    void startedEmailsArriveAndTheirLinksWork(CapturedOutput output) throws Exception {
        MAIL.hold();
        var workers = twoSendAndTheOthersWait();

        var closing = CompletableFuture.runAsync(application::close);
        // From here on, both threads are interrupted.
        await("the line is empty", () -> output.getOut().contains("6 reset links not sent"));
        MAIL.release();
        closing.get(20, TimeUnit.SECONDS);

        assertEnd(workers);
        assertThat(MAIL.emails()).hasSize(2);
        assertThat(openLinks()).isEqualTo(2);
        assertEveryLinkWorks();
    }

    /** Both threads wait for the row of their account. The lock is free again while the application waits for them. */
    @Test
    void lockReleasedDuringTheStopLetsBothFinish(CapturedOutput output) throws Exception {
        try (var lock = new AccountLock()) {
            var workers = twoWaitForTheLockAndTheOthersInTheLine(lock);
            var pool = application.getBean(HikariDataSource.class);

            var closing = CompletableFuture.runAsync(application::close);
            await("the line is empty", () -> output.getOut().contains("6 reset links not sent"));
            assertThat(lock.waiting()).as("the interrupt does not end them").hasSize(2);
            assertThat(pool.isClosed()).as("the application waits").isFalse();
            assertThat(MAIL.connections()).as("no email before the commit").isZero();
            lock.release();
            closing.get(20, TimeUnit.SECONDS);

            assertEnd(workers);
            assertThat(pool.isClosed()).isTrue();
        }
        assertThat(openLinks()).isEqualTo(2);
        assertThat(MAIL.emails()).hasSize(2);
        assertEveryLinkWorks();
        assertThat(output).doesNotContain("example.test", "Reset link not sent");
    }

    /** The lock is held until everything is closed. Neither a link nor an email may be left. */
    @Test
    void lockHeldPastTheStopLeavesNothingHalfDone(CapturedOutput output) throws Exception {
        try (var lock = new AccountLock()) {
            var workers = twoWaitForTheLockAndTheOthersInTheLine(lock);
            var pool = application.getBean(HikariDataSource.class);

            var begin = System.nanoTime();
            application.close();

            // The time that Docker leaves is 35 seconds (app.yaml).
            assertThat(Duration.ofNanos(System.nanoTime() - begin)).isLessThan(Duration.ofSeconds(25));
            assertThat(pool.isClosed()).isTrue();
            assertThat(lock.isHeld()).isTrue();
            assertEnd(workers);
            assertThat(lock.stateForOthers()).as("the rows are still locked").isEqualTo(LOCK_NOT_AVAILABLE);
            lock.release();
            await("PostgreSQL has ended both statements", () -> lock.waiting().isEmpty());
            // Not at once: a statement that has waited gets the lock for a moment, until PostgreSQL ends it.
            await("the rows are free", () -> lock.stateForOthers().equals(SUCCESS));
        }
        assertThat(openLinks()).isZero();
        assertThat(MAIL.connections()).isZero();
        assertThat(output)
                .containsOnlyOnce("6 reset links not sent: the application is stopping")
                .doesNotContain("example.test");

        // Whoever asks again gets a link. The first application has the same code and the same database.
        assertThat(request("an0@example.test").status()).isEqualTo(202);
        await("an email", () -> MAIL.emails().size() == 1);
        assertEveryLinkWorks();
    }

    private void assertEveryLinkWorks() {
        for (var email : List.copyOf(MAIL.emails())) {
            var token = email.text().replaceAll("(?s).*#token=(\\S+).*", "$1");
            assertThat(reset(token, NEW_PASSWORD).status()).isEqualTo(204);
        }
    }

    /** Holds the rows of all accounts, as a password change does. On a connection that belongs to no application. */
    private final class AccountLock implements AutoCloseable {

        private final Connection connection;
        private final int process;

        AccountLock() throws SQLException {
            connection = owner.getDataSource().getConnection();
            connection.setAutoCommit(false);
            process = new JdbcTemplate(new SingleConnectionDataSource(connection, true))
                    .queryForObject("SELECT pg_backend_pid()", Integer.class);
        }

        void take() throws SQLException {
            try (var statement = connection.createStatement()) {
                statement.execute("SELECT id FROM user_account FOR NO KEY UPDATE");
            }
        }

        /** Processes of PostgreSQL that wait for this lock, by its own account. */
        List<Integer> waiting() {
            return sql.queryForList(
                    "SELECT pid FROM pg_stat_activity WHERE wait_event_type = 'Lock' AND ? = ANY (pg_blocking_pids(pid))",
                    Integer.class,
                    process);
        }

        /** What somebody else gets who wants the same rows, on another connection. Never waits, and keeps no lock. */
        String stateForOthers() {
            try (var other = owner.getDataSource().getConnection()) {
                other.setAutoCommit(false);
                try (var statement = other.createStatement()) {
                    statement.execute("SELECT id FROM user_account FOR NO KEY UPDATE NOWAIT");
                    return SUCCESS;
                } catch (SQLException refused) {
                    return refused.getSQLState();
                } finally {
                    other.rollback();
                }
            } catch (SQLException broken) {
                throw new IllegalStateException("No answer about the lock", broken);
            }
        }

        /** Only that the connection and its transaction are there. {@link #stateForOthers} asks for the lock. */
        boolean isHeld() throws SQLException {
            return connection.isValid(1) && !connection.getAutoCommit();
        }

        void release() throws SQLException {
            connection.rollback();
        }

        @Override
        public void close() throws SQLException {
            connection.close();
        }
    }

    private Set<Thread> twoWaitForTheLockAndTheOthersInTheLine(AccountLock lock) throws Exception {
        for (int i = 0; i < REQUESTS; i++) {
            account("an" + i + "@example.test", HASH);
        }
        lock.take();
        ask();
        await("two threads wait for the lock", () -> lock.waiting().size() == 2);
        return newWorkers();
    }

    private void ask() {
        var browser = new Browser(application.getEnvironment().getRequiredProperty("local.server.port", Integer.class));
        for (int i = 0; i < REQUESTS; i++) {
            assertThat(request(browser, "an" + i + "@example.test").status()).isEqualTo(202);
        }
    }

    private Set<Thread> newWorkers() {
        var workers = workers();
        workers.removeAll(before);
        assertThat(workers).hasSize(2);
        return workers;
    }

    private Set<Thread> twoSendAndTheOthersWait() throws InterruptedException {
        for (int i = 0; i < REQUESTS; i++) {
            account("an" + i + "@example.test", HASH);
        }
        ask();
        await("two emails are being sent", () -> MAIL.connections() == 2);
        return newWorkers();
    }

    private static Set<Thread> workers() {
        var threads = Thread.getAllStackTraces().keySet();
        threads.removeIf(thread -> !thread.getName().startsWith("reset-link-"));
        return threads;
    }

    private static void assertEnd(Set<Thread> workers) throws InterruptedException {
        for (var worker : workers) {
            assertThat(worker.join(Duration.ofSeconds(20)))
                    .as("thread has ended")
                    .isTrue();
        }
    }
}
