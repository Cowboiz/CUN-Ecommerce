package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.Browser;
import com.cun.fixture.TestDatabase;
import com.zaxxer.hikari.HikariDataSource;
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

/** A second application on the same database is stopped while it sends emails and more requests wait (ID-14). */
@Tag("database")
@ExtendWith(OutputCaptureExtension.class)
class PasswordResetShutdownTests extends PasswordResetTestBase {

    private static final int REQUESTS = 8;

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
        for (var email : List.copyOf(MAIL.emails())) {
            var token = email.text().replaceAll("(?s).*#token=(\\S+).*", "$1");
            assertThat(reset(token, NEW_PASSWORD).status()).isEqualTo(204);
        }
    }

    private Set<Thread> twoSendAndTheOthersWait() throws InterruptedException {
        var browser = new Browser(application.getEnvironment().getRequiredProperty("local.server.port", Integer.class));
        for (int i = 0; i < REQUESTS; i++) {
            var email = "an" + i + "@example.test";
            account(email, HASH);
            assertThat(request(browser, email).status()).isEqualTo(202);
        }
        await("two emails are being sent", () -> MAIL.connections() == 2);
        var workers = workers();
        workers.removeAll(before);
        assertThat(workers).hasSize(2);
        return workers;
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
