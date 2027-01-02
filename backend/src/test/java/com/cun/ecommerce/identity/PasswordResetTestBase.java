package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.MailServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** The application with a mail server on this computer. */
public abstract class PasswordResetTestBase extends LoginTestBase {

    /**
     * A thread for each action that waits. The common pool of Java has one thread less than the computer has processors, and the
     * HTTP client needs it too: on a small computer the waiting actions stop each other.
     */
    protected static final Executor THREADS = Executors.newVirtualThreadPerTaskExecutor();

    protected static final String SITE = "https://shop.example.test";
    protected static final String NEW_PASSWORD = "seven-green-umbrellas";
    protected static final MailServer MAIL = start();
    private static final Pattern LINK = Pattern.compile(Pattern.quote(SITE) + "/reset-password#token=(\\S+)");

    protected TransactionTemplate transaction;

    @Autowired
    protected void transactions(PlatformTransactionManager manager) {
        transaction = new TransactionTemplate(manager);
    }

    private static MailServer start() {
        try {
            return new MailServer();
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    @DynamicPropertySource
    protected static void mailServer(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", () -> "localhost");
        registry.add("spring.mail.port", MAIL::port);
        // EmailSenderTests checks the real value.
        registry.add("spring.mail.properties.mail.smtp.timeout", () -> 1500);
        registry.add("cun.identity.email.from", () -> "CUN <no-reply@cun.test>");
        registry.add("cun.identity.email.site", () -> SITE);
    }

    @BeforeEach
    protected void noEmailsAndNoEntries() {
        MAIL.reset();
        owner.execute("TRUNCATE audit_log");
    }

    protected Answer request(String email, String... headers) {
        return request(new Browser(port), email, headers);
    }

    protected static Answer request(Browser browser, String email, String... headers) {
        return post(browser, "password-reset-requests", Map.of("email", email), headers);
    }

    protected static Answer reset(Browser browser, String token, String password) {
        return post(browser, "password-resets", Map.of("token", token, "newPassword", password));
    }

    protected Answer reset(String token, String password) {
        return reset(new Browser(port), token, password);
    }

    private static Answer post(Browser browser, String path, Map<String, String> body, String... headers) {
        if (browser.token() == null) {
            browser.me();
        }
        return browser.send(
                HttpMethod.POST, "/api/v1/auth/" + path, JsonMapper.shared().writeValueAsString(body), headers);
    }

    /** Asks for a link and takes the token out of the email. */
    protected String tokenFromEmail(int numberOfEmails) throws InterruptedException {
        assertThat(request(EMAIL).status()).isEqualTo(202);
        var link = LINK.matcher(MAIL.await(numberOfEmails).text());
        assertThat(link.find()).as("the email has a link").isTrue();
        return link.group(1);
    }

    /** A working link without an email, for tests that need many. */
    protected String newToken(UUID owner) {
        var bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        var token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sql.update(
                "INSERT INTO password_reset_token (user_id, token_hash, expires_at)"
                        + " VALUES (?, sha256(?::bytea), now() + interval '30 minutes')",
                owner,
                token.getBytes());
        return token;
    }

    protected int openLinks() {
        return sql.queryForObject("SELECT count(*) FROM password_reset_token WHERE used_at IS NULL", Integer.class);
    }

    protected int version() {
        return sql.queryForObject("SELECT security_version FROM user_account WHERE id = ?", Integer.class, account);
    }

    protected String storedHash() {
        return sql.queryForObject("SELECT password_hash FROM user_account WHERE id = ?", String.class, account);
    }

    /** Everything that a reset changes, to show that nothing has changed. */
    protected List<Object> state() {
        return List.of(
                sql.queryForObject("SELECT a::text FROM user_account a WHERE id = ?", String.class, account),
                sql.queryForList("SELECT t::text FROM password_reset_token t ORDER BY id", String.class),
                entries());
    }

    protected List<String> entries() {
        return sql.queryForList(
                "SELECT actor_type || ' ' || (actor_id = target_id) || ' ' || action || ' ' || details FROM audit_log",
                String.class);
    }

    protected static void await(String what, BooleanSupplier condition) throws InterruptedException {
        var end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(10);
        }
        assertThat(condition.getAsBoolean()).as(what).isTrue();
    }

    /** Until so many statements of the application wait for a lock of another transaction. */
    protected void awaitWaiting(int statements) throws InterruptedException {
        await(
                statements + " statements wait",
                () -> sql.queryForObject(
                                "SELECT count(*) FROM pg_stat_activity WHERE usename = 'cun_app' AND wait_event_type = 'Lock'",
                                Integer.class)
                        == statements);
    }

    /** The same inside a transaction of this test. */
    protected void waitFor(int statements) {
        try {
            // From another connection, because this one is inside the transaction.
            var outside = CompletableFuture.runAsync(
                    () -> {
                        try {
                            awaitWaiting(statements);
                        } catch (InterruptedException error) {
                            throw new IllegalStateException(error);
                        }
                    },
                    THREADS);
            outside.get(30, TimeUnit.SECONDS);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }

    protected void lockAccount() {
        sql.queryForList("SELECT id FROM user_account WHERE id = ? FOR NO KEY UPDATE", account);
    }

    /** Starts the actions one after another while the account is locked, so they get the lock in this order. */
    protected List<Answer> whileLocked(List<Supplier<Answer>> actions, Runnable beforeCommit) {
        var running = transaction.execute(status -> {
            lockAccount();
            var started = new ArrayList<CompletableFuture<Answer>>();
            for (var action : actions) {
                started.add(CompletableFuture.supplyAsync(action, THREADS));
                waitFor(started.size());
            }
            beforeCommit.run();
            return started;
        });
        return running.stream()
                .map(it -> it.orTimeout(20, TimeUnit.SECONDS).join())
                .toList();
    }
}
