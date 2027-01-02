package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.cun.ecommerce.identity.internal.persistence.AccountSecurity;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import com.cun.fixture.MailServer;
import com.cun.fixture.MailServer.Behaviour;
import com.cun.fixture.TestDatabase;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/** ID-10. Starts as CunApplication.command() does; a script takes the place of the person at the terminal. */
@Tag("database")
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        properties = {
            "cun.command=grant-first-admin",
            "spring.main.lazy-initialization=true",
            "cun.identity.password-hashing.max-wait=60s",
            "cun.identity.email.from=CUN <no-reply@cun.test>",
            "cun.identity.email.site=https://shop.example.test"
        })
class FirstAdminCommandTests {

    private static final String EMAIL = "operator@example.test";
    private static final String PASSWORD = "violet-kettle-on-a-boat";
    private static final String HASH = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(PASSWORD);
    private static final MailServer MAIL = start();
    private static final Pattern CODE = Pattern.compile("(?m)^\\d{8}$");

    @Autowired
    FirstAdminCommand command;

    @Autowired
    AccountChanges changes;

    @Autowired
    JdbcTemplate sql;

    @Autowired
    Flyway flyway;

    @Autowired
    PlatformTransactionManager transactions;

    JdbcTemplate owner;
    UUID account;

    private static MailServer start() {
        try {
            return new MailServer();
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
        registry.add("spring.mail.host", () -> "localhost");
        registry.add("spring.mail.port", MAIL::port);
    }

    @BeforeEach
    void oneCustomerWithAnOpenLink() {
        owner = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        removeAccounts();
        MAIL.reset();
        account = customer(EMAIL);
        sql.update(
                "INSERT INTO password_reset_token (user_id, token_hash, expires_at)"
                        + " VALUES (?, sha256('a'), now() + interval '30 minutes')",
                account);
    }

    @AfterEach
    void removeAccounts() {
        owner.execute("TRUNCATE user_account, user_role, password_reset_token, address, shop_history, shop, audit_log");
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    private UUID customer(String email) {
        var id = sql.queryForObject(
                "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (uuidv7(), ?, ?, 'An') RETURNING id",
                UUID.class,
                email,
                HASH);
        sql.update("INSERT INTO user_role (user_id, role) VALUES (?, 'CUSTOMER')", id);
        return id;
    }

    /** Gives the answers in this order and keeps everything that is shown. No answer left: the input is closed. */
    private static class Script implements Terminal {

        private final List<Supplier<String>> answers;
        private final StringBuilder screen = new StringBuilder();
        private final List<String> hiddenQuestions = new ArrayList<>();

        @SafeVarargs
        Script(Supplier<String>... answers) {
            this.answers = new ArrayList<>(List.of(answers));
        }

        @Override
        public void say(String text) {
            screen.append(text).append('\n');
        }

        @Override
        public String ask(String question) {
            say(question);
            return answers.isEmpty() ? null : answers.removeFirst().get();
        }

        @Override
        public String askHidden(String question) {
            hiddenQuestions.add(question);
            return ask(question);
        }
    }

    private static Supplier<String> type(String text) {
        return () -> text;
    }

    /** Reads the last email, as the operator does. */
    private static String code() {
        var code = CODE.matcher(MAIL.emails().getLast().text());
        assertThat(code.find()).as("the email has a code").isTrue();
        return code.group();
    }

    private static String wrongCode() {
        return code().startsWith("0") ? "1" + code().substring(1) : "0" + code().substring(1);
    }

    private static final Supplier<String> CONFIRM = type("GRANT ADMIN");

    private boolean run(Script script) {
        return command.grant(script, InstantSource.system());
    }

    private List<String> admins() {
        return sql.queryForList(
                "SELECT email FROM user_account JOIN user_role ON user_id = id WHERE role = 'ADMIN'", String.class);
    }

    private void assertNothingChanged() {
        assertThat(admins()).isEmpty();
        assertThat(sql.queryForObject("SELECT count(*) FROM audit_log", Integer.class))
                .isZero();
        assertThat(sql.queryForObject("SELECT security_version FROM user_account WHERE id = ?", Integer.class, account))
                .isZero();
        assertThat(sql.queryForObject("SELECT count(*) FROM password_reset_token", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void bothProofsAndTheConfirmationMakeTheFirstAdmin(CapturedOutput output) {
        var script = new Script(type(" Operator@Example.test "), type(PASSWORD), () -> " " + code() + " ", CONFIRM);

        assertThat(run(script)).isTrue();

        assertThat(admins()).containsExactly(EMAIL);
        assertThat(sql.queryForList("SELECT role FROM user_role ORDER BY role", String.class))
                .containsExactly("ADMIN", "CUSTOMER");
        assertThat(sql.queryForMap("SELECT security_version, updated_at > created_at AS updated FROM user_account"))
                .containsEntry("security_version", 1)
                .containsEntry("updated", true);
        assertThat(sql.queryForObject("SELECT count(*) FROM password_reset_token", Integer.class))
                .isZero();
        assertThat(sql.queryForMap("SELECT actor_type, actor_id, action, target_id, details::text, correlation_id"
                        + " FROM audit_log"))
                .containsEntry("actor_type", "COMMAND")
                .containsEntry("actor_id", null)
                .containsEntry("action", "ROLE_GRANTED")
                .containsEntry("target_id", account)
                .containsEntry("details", "{\"role\": \"ADMIN\"}")
                .containsEntry("correlation_id", null);

        // Enough to notice the wrong account or server, and no secret.
        assertThat(script.screen).contains(account.toString(), "Registered:", "jdbc:postgresql://", "Log in again");
        assertThat(script.hiddenQuestions).containsExactly("Password", "Code");
        assertThat(MAIL.emails()).hasSize(1).allMatch(email -> email.recipient().equals(EMAIL));
        assertThat((script.screen + output.getAll()).toLowerCase())
                .doesNotContain(PASSWORD, code(), HASH.toLowerCase(), EMAIL);
    }

    @Test
    void thereIsNoSecondFirstAdmin() {
        assertThat(run(new Script(type(EMAIL), type(PASSWORD), FirstAdminCommandTests::code, CONFIRM)))
                .isTrue();
        customer("other@example.test");
        var script = new Script(type("other@example.test"), type(PASSWORD), FirstAdminCommandTests::code, CONFIRM);

        assertThat(run(script)).isFalse();

        assertThat(script.screen).containsOnlyOnce("There is an admin already. Nothing was changed.");
        assertThat(MAIL.emails()).hasSize(1);
        assertThat(admins()).containsExactly(EMAIL);
    }

    /** Both have given all proofs and confirm at the same moment, for different accounts. */
    @RepeatedTest(5)
    void ofTwoCommandsAtOnceOneSucceeds() {
        customer("other@example.test");
        var together = new CyclicBarrier(2);
        var results = List.of(EMAIL, "other@example.test").stream()
                .map(email -> CompletableFuture.supplyAsync(() -> run(new Script(
                        type(email),
                        type(PASSWORD),
                        () -> CODE.matcher(MAIL.emails().stream()
                                        .filter(it -> it.recipient().equals(email))
                                        .findFirst()
                                        .orElseThrow()
                                        .text())
                                .results()
                                .findFirst()
                                .orElseThrow()
                                .group(),
                        () -> {
                            try {
                                together.await(20, TimeUnit.SECONDS);
                            } catch (Exception error) {
                                throw new IllegalStateException(error);
                            }
                            return "GRANT ADMIN";
                        }))))
                .toList()
                .stream()
                .map(CompletableFuture::join)
                .toList();

        assertThat(results).containsExactlyInAnyOrder(true, false);
        assertThat(admins()).hasSize(1);
        assertThat(sql.queryForObject("SELECT count(*) FROM audit_log", Integer.class))
                .isEqualTo(1);
    }

    /** The second transaction starts its check only after the first has ended, whatever the scheduler does. */
    @Test
    void secondCommandWaitsForTheFirst() throws Exception {
        var other = customer("other@example.test");
        var second = new TransactionTemplate(transactions).execute(status -> {
            assertThat(changes.grantFirstAdmin(account, 0)).isEqualTo(AccountChanges.Grant.GRANTED);
            var waiting = CompletableFuture.supplyAsync(() -> changes.grantFirstAdmin(other, 0));
            try {
                Thread.sleep(500);
            } catch (InterruptedException error) {
                throw new IllegalStateException(error);
            }
            assertThat(waiting).isNotDone();
            return waiting;
        });

        assertThat(second.get(20, TimeUnit.SECONDS)).isEqualTo(AccountChanges.Grant.ADMIN_EXISTS);
        assertThat(admins()).containsExactly(EMAIL);
    }

    /** RL-8 */
    @ParameterizedTest
    @ValueSource(strings = {"wrong password", "unknown address", "locked account"})
    void threeWrongPasswordsEndTheCommand(String reason) {
        if (reason.startsWith("locked")) {
            sql.update("UPDATE user_account SET status = 'LOCKED'");
        }
        var email = type(reason.startsWith("unknown") ? "nobody@example.test" : EMAIL);
        var password = type(reason.startsWith("wrong") ? "another-violet-kettle" : PASSWORD);
        var script = new Script(
                email, password, email, password, email, password, type(EMAIL), type(PASSWORD), () -> "x", CONFIRM);

        assertThat(run(script)).isFalse();

        // The same text for all three reasons.
        assertThat(script.screen).hasToString("""
                Email
                Password
                Unknown address, wrong password or locked account.
                """.repeat(3) + "Too many wrong attempts. Nothing was changed.\n");
        assertThat(MAIL.emails()).isEmpty();
        assertNothingChanged();
    }

    /** RL-8: wrong passwords and wrong codes count together. */
    @Test
    void wrongPasswordAndTwoWrongCodesEndTheCommand() {
        var script = new Script(
                type(EMAIL),
                type("another-violet-kettle"),
                type(EMAIL),
                type(PASSWORD),
                FirstAdminCommandTests::wrongCode,
                FirstAdminCommandTests::wrongCode,
                FirstAdminCommandTests::code,
                CONFIRM);

        assertThat(run(script)).isFalse();

        assertThat(script.screen).endsWith("Wrong code.\nToo many wrong attempts. Nothing was changed.\n");
        assertNothingChanged();
    }

    @Test
    void afterTwoMistakesTheThirdTryCanSucceed() {
        assertThat(run(new Script(
                        type(EMAIL),
                        type("another-violet-kettle"),
                        type(EMAIL),
                        type(PASSWORD),
                        FirstAdminCommandTests::wrongCode,
                        FirstAdminCommandTests::code,
                        CONFIRM)))
                .isTrue();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 1})
    void codeEndsAfterTenMinutes(int secondsFromTheEnd) {
        var now = Instant.parse("2026-12-28T10:00:00Z");
        var time = new ArrayList<>(List.of(now, now.plus(Duration.ofMinutes(10)).plusSeconds(secondsFromTheEnd)));
        var script = new Script(type(EMAIL), type(PASSWORD), FirstAdminCommandTests::code, CONFIRM);

        assertThat(command.grant(script, () -> time.size() > 1 ? time.removeFirst() : time.getFirst()))
                .isEqualTo(secondsFromTheEnd < 0);

        if (secondsFromTheEnd >= 0) {
            assertThat(script.screen).endsWith("The code has expired. Nothing was changed.\n");
            assertNothingChanged();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "yes", "grant admin", "GRANT ADMIN ", "GRANT"})
    void onlyTheExactConfirmationCounts(String typed) {
        var script = new Script(type(EMAIL), type(PASSWORD), FirstAdminCommandTests::code, type(typed));

        assertThat(run(script)).isFalse();

        assertThat(script.screen).endsWith("Not confirmed. Nothing was changed.\n");
        assertNothingChanged();
    }

    /** The operator closes the window or the input at each question. */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void closedInputChangesNothing(int answered) {
        var script = new Script(type(EMAIL), type(PASSWORD), FirstAdminCommandTests::code, CONFIRM);
        while (script.answers.size() > answered) {
            script.answers.removeLast();
        }

        assertThat(run(script)).isFalse();

        assertThat(script.screen).endsWith("Nothing was changed.\n");
        assertNothingChanged();
    }

    enum Meanwhile {
        PASSWORD_CHANGED(
                "UPDATE user_account SET password_hash = '{bcrypt}new', security_version = security_version + 1"),
        LOCKED("UPDATE user_account SET status = 'LOCKED'"),
        ADMIN_CREATED(
                "INSERT INTO user_role (user_id, role) SELECT id, 'ADMIN' FROM user_account WHERE email = 'other@example.test'");

        final String statement;

        Meanwhile(String statement) {
            this.statement = statement;
        }
    }

    /** After the proofs and before the confirmation. The proof of the password is then no longer true. */
    @ParameterizedTest
    @EnumSource
    void changeBetweenTheStepsIsNoticed(Meanwhile change) {
        customer("other@example.test");
        var script = new Script(type(EMAIL), type(PASSWORD), FirstAdminCommandTests::code, () -> {
            sql.update(change.statement);
            return "GRANT ADMIN";
        });

        assertThat(run(script)).isFalse();

        assertThat(script.screen).endsWith("Nothing was changed.\n");
        assertThat(admins()).doesNotContain(EMAIL);
        assertThat(sql.queryForObject("SELECT count(*) FROM audit_log", Integer.class))
                .isZero();
    }

    /** A reset that holds the account commits first; the command has waited and sees the new version. */
    @Test
    void resetAtTheSameTimeWins() {
        var transaction = new TransactionTemplate(transactions);
        var grant = transaction.execute(status -> {
            assertThat(changes.resetPassword(account, sha256OfA(), "{bcrypt}new"))
                    .isTrue();
            var waiting = CompletableFuture.supplyAsync(() -> changes.grantFirstAdmin(account, 0));
            try {
                Thread.sleep(500);
            } catch (InterruptedException error) {
                throw new IllegalStateException(error);
            }
            assertThat(waiting).isNotDone();
            return waiting;
        });

        assertThat(grant.orTimeout(20, TimeUnit.SECONDS).join()).isEqualTo(AccountChanges.Grant.ACCOUNT_CHANGED);
        assertThat(admins()).isEmpty();
    }

    /** The other order: the open link ends with the new role, so nobody becomes an admin by an older email. */
    @Test
    void openLinkCannotTakeOverTheNewAdmin() {
        assertThat(changes.grantFirstAdmin(account, 0)).isEqualTo(AccountChanges.Grant.GRANTED);

        assertThat(changes.resetPassword(account, sha256OfA(), "{bcrypt}new")).isFalse();
        assertThat(sql.queryForObject("SELECT password_hash FROM user_account", String.class))
                .isEqualTo(HASH);
    }

    private byte[] sha256OfA() {
        return sql.queryForObject("SELECT sha256('a')", byte[].class);
    }

    @Test
    void withoutTheAuditEntryThereIsNoAdmin(CapturedOutput output) {
        owner.execute("ALTER TABLE audit_log ADD CONSTRAINT no_entry CHECK (false) NOT VALID");
        var script = new Script(type(EMAIL), type(PASSWORD), FirstAdminCommandTests::code, CONFIRM);
        try {
            assertThat(run(script)).isFalse();
        } finally {
            owner.execute("ALTER TABLE audit_log DROP CONSTRAINT no_entry");
        }

        assertNothingChanged();
        assertThat(script.screen).endsWith("The command failed. Run it again: it says whether an admin exists now.\n");
        assertThat(output).contains("SQLState 23514").doesNotContain(EMAIL);
    }

    @Test
    void failingMailServerEndsTheCommand(CapturedOutput output) {
        MAIL.behave(Behaviour.REFUSING);
        var script = new Script(type(EMAIL), type(PASSWORD), CONFIRM, CONFIRM);

        assertThat(run(script)).isFalse();

        assertThat(script.screen).endsWith("The email could not be sent. Nothing was changed.\n");
        assertThat(output).contains("The code was not sent").doesNotContain(EMAIL);
        assertNothingChanged();
    }

    @Test
    void withoutEmailSettingsItAsksNothing(
            @Autowired UserAccountRepository accounts,
            @Autowired AccountSecurity security,
            @Autowired PasswordHasher passwords,
            @Autowired Environment environment) {
        var emails = mock(EmailSender.class);
        var unconfigured = new FirstAdminCommand(accounts, security, changes, passwords, emails, environment);
        var script = new Script(type(EMAIL), type(PASSWORD));

        assertThat(unconfigured.grant(script, InstantSource.system())).isFalse();
        assertThat(script.screen).hasToString("Email is not configured. Nothing was changed.\n");
    }

    @Test
    void commandHasNoWebServer(@Autowired ApplicationContext application) {
        assertThat(application).isNotInstanceOf(WebApplicationContext.class);
    }
}
