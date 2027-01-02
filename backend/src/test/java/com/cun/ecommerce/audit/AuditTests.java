package com.cun.ecommerce.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.cun.ecommerce.audit.AuditEvent.PasswordChanged;
import com.cun.ecommerce.audit.AuditEvent.PasswordReset;
import com.cun.ecommerce.audit.AuditEvent.RoleGranted;
import com.cun.ecommerce.common.Role;
import com.cun.fixture.TestDatabase;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An action and its entry exist together or not at all (ID-19), in a real PostgreSQL. The action is a change of the display
 * name, because no real one is audited yet.
 */
@Tag("database")
@SpringBootTest
class AuditTests {

    private static final AuditActor COMMAND = new AuditActor.Command();

    @Autowired
    AuditApi audit;

    /** As cun_app, on the connection of the running transaction. */
    @Autowired
    JdbcTemplate app;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    Flyway flyway;

    /** On connections of its own, so it sees only what is committed. */
    JdbcTemplate owner;

    TransactionTemplate transaction;
    UUID account;

    @DynamicPropertySource
    static void databaseOfThisRun(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @BeforeEach
    void oneAccount() {
        owner = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        transaction = new TransactionTemplate(transactions);
        account = app.queryForObject("""
                INSERT INTO user_account (id, email, password_hash, display_name)
                VALUES (uuidv7(), 'an@example.test', '{bcrypt}invented', 'old') RETURNING id""", UUID.class);
    }

    @AfterEach
    void cleanUp() {
        MDC.clear();
        owner.execute("TRUNCATE audit_log, user_account, user_role, password_reset_token, address, shop_history, shop");
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    @Test
    void actionAndEntryAreCommittedTogether() {
        var correlation = UUID.randomUUID();
        MDC.put("requestId", "0901234567");
        MDC.put("correlationId", correlation.toString());

        transaction.executeWithoutResult(status -> {
            rename();
            audit.append(new AuditActor.Account(account), new PasswordChanged(account));
            // Not REQUIRES_NEW: nothing is visible from outside before the action itself is committed.
            assertThat(owner.queryForObject("SELECT count(*) FROM audit_log", Integer.class))
                    .isZero();
        });

        assertThat(name()).isEqualTo("new");
        assertThat(owner.queryForMap("""
                SELECT actor_type, actor_id, action, target_type, target_id, details::text AS details, correlation_id,
                       uuid_extract_version(id)::int AS version, created_at BETWEEN now() - interval '1 minute' AND now() AS now
                  FROM audit_log"""))
                .containsEntry("actor_type", "ACCOUNT")
                .containsEntry("actor_id", account)
                .containsEntry("action", "PASSWORD_CHANGED")
                .containsEntry("target_type", "ACCOUNT")
                .containsEntry("target_id", account)
                .containsEntry("details", "{}")
                .containsEntry("correlation_id", correlation)
                .containsEntry("version", 7)
                .containsEntry("now", true);
        // The same transaction wrote both rows.
        assertThat(owner.queryForObject("SELECT a.xmin = u.xmin FROM audit_log a, user_account u", Boolean.class))
                .isTrue();
    }

    @Test
    void undoneActionLeavesNoEntry() {
        transaction.executeWithoutResult(status -> {
            rename();
            audit.append(COMMAND, new PasswordReset(account));
            assertThat(app.queryForObject("SELECT count(*) FROM audit_log", Integer.class))
                    .isEqualTo(1);
            status.setRollbackOnly();
        });
        assertNothingHappened();

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
                    rename();
                    audit.append(COMMAND, new PasswordReset(account));
                    throw new IllegalStateException("The action fails after its entry");
                }))
                .isInstanceOf(IllegalStateException.class);
        assertNothingHappened();
    }

    /** The entry is refused, or the whole table is missing. */
    @ParameterizedTest
    @ValueSource(strings = {"ADD CONSTRAINT broken CHECK (false) NOT VALID", "RENAME TO gone"})
    void withoutAnEntryTheActionIsUndone(String fault) {
        owner.execute("ALTER TABLE audit_log " + fault);
        try {
            assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
                        rename();
                        audit.append(COMMAND, new PasswordReset(account));
                    }))
                    .isInstanceOf(DataAccessException.class);
            assertThat(name()).isEqualTo("old");

            // Also if somebody catches the exception to let the action succeed.
            assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
                        rename();
                        assertThatThrownBy(() -> audit.append(COMMAND, new PasswordReset(account)))
                                .isInstanceOf(DataAccessException.class);
                    }))
                    .isInstanceOf(UnexpectedRollbackException.class);
            assertThat(name()).isEqualTo("old");
        } finally {
            owner.execute(
                    fault.startsWith("ADD")
                            ? "ALTER TABLE audit_log DROP CONSTRAINT broken"
                            : "ALTER TABLE gone RENAME TO audit_log");
        }
        assertNothingHappened();
    }

    @Test
    void entryWithoutATransactionIsRefused() {
        assertThatThrownBy(() -> audit.append(COMMAND, new PasswordReset(account)))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertNothingHappened();
    }

    /** Every event, so each name in Java must also be in the constraint, and the other way round. */
    @Test
    void namesInJavaAndInTheDatabaseAreTheSame() {
        var events =
                List.of(new PasswordChanged(account), new PasswordReset(account), new RoleGranted(account, Role.ADMIN));
        assertThat(events).extracting(Object::getClass).containsExactlyInAnyOrder((Class<?>[])
                AuditEvent.class.getPermittedSubclasses());

        transaction.executeWithoutResult(status -> events.forEach(event -> audit.append(COMMAND, event)));

        assertThat(owner.queryForList("SELECT action || ' ' || details FROM audit_log ORDER BY 1", String.class))
                .containsExactly("PASSWORD_CHANGED {}", "PASSWORD_RESET {}", "ROLE_GRANTED {\"role\": \"ADMIN\"}");
        assertThat(owner.queryForList("""
                SELECT (regexp_matches(pg_get_constraintdef(oid), '''([A-Z_]+)''', 'g'))[1]
                  FROM pg_constraint WHERE conname = 'audit_log_action_known' ORDER BY 1""", String.class))
                .containsExactlyElementsOf(Stream.concat(
                                owner.queryForList("SELECT action FROM audit_log", String.class).stream(),
                                // V10 already knows the decisions of M3-03 and M3-04. Each leaves this list with its
                                // event.
                                Stream.of(
                                        "SHOP_APPROVED",
                                        "SHOP_NAME_APPROVED",
                                        "SHOP_NAME_REJECTED",
                                        "SHOP_REINSTATED",
                                        "SHOP_REJECTED",
                                        "SHOP_SUSPENDED"))
                        .sorted()
                        .toList());
        // A command has neither an account nor a request.
        assertThat(owner.queryForObject(
                        "SELECT count(*) FROM audit_log WHERE actor_type = 'COMMAND' AND actor_id IS NULL AND correlation_id IS NULL",
                        Integer.class))
                .isEqualTo(3);
    }

    static Stream<Arguments> brokenRules() {
        return Stream.of(
                Arguments.of(
                        "audit_log_actor_type_known",
                        "'SYSTEM', NULL, 'PASSWORD_RESET', 'ACCOUNT', uuidv7(), '{}', NULL"),
                Arguments.of(
                        "audit_log_actor_complete",
                        "'ACCOUNT', NULL, 'PASSWORD_RESET', 'ACCOUNT', uuidv7(), '{}', NULL"),
                Arguments.of(
                        "audit_log_actor_complete",
                        "'COMMAND', uuidv7(), 'PASSWORD_RESET', 'ACCOUNT', uuidv7(), '{}', NULL"),
                Arguments.of(
                        "audit_log_action_known",
                        "'COMMAND', NULL, 'an@example.test', 'ACCOUNT', uuidv7(), '{}', NULL"),
                Arguments.of(
                        "audit_log_target_type_known",
                        "'COMMAND', NULL, 'PASSWORD_RESET', 'PRODUCT', uuidv7(), '{}', NULL"),
                Arguments.of(
                        "audit_log_details_object",
                        "'COMMAND', NULL, 'PASSWORD_RESET', 'ACCOUNT', uuidv7(), '\"text\"', NULL"));
    }

    /** Refused because of exactly this constraint: without it, the same row is accepted. */
    @ParameterizedTest
    @MethodSource
    void brokenRules(String constraint, String values) {
        var insert =
                "INSERT INTO audit_log (actor_type, actor_id, action, target_type, target_id, details, correlation_id)"
                        + " VALUES (" + values + ")";

        assertThat(catchThrowableOfType(DataAccessException.class, () -> app.update(insert)))
                .hasMessageContaining("\"" + constraint + "\"");
        new TransactionTemplate(new JdbcTransactionManager(owner.getDataSource())).executeWithoutResult(status -> {
            status.setRollbackOnly();
            owner.execute("ALTER TABLE audit_log DROP CONSTRAINT " + constraint);
            assertThat(owner.update(insert)).isEqualTo(1);
        });
        assertNothingHappened();
    }

    /** The type of the column is the protection: a name or a number that a client chose does not fit. */
    @ParameterizedTest
    @ValueSource(strings = {"0901234567", "Nguyen_Van_An", "an@example.test", "request-0001"})
    void correlationIdCannotHoldText(String text) {
        var insert = "INSERT INTO audit_log (actor_type, action, target_type, target_id, details, correlation_id)"
                + " VALUES ('COMMAND', 'PASSWORD_RESET', 'ACCOUNT', uuidv7(), '{}', '" + text + "')";

        assertThat(((SQLException) catchThrowableOfType(DataAccessException.class, () -> app.update(insert))
                                .getMostSpecificCause())
                        .getSQLState())
                .isEqualTo("22P02");
        assertNothingHappened();
    }

    private void rename() {
        assertThat(app.update("UPDATE user_account SET display_name = 'new'")).isEqualTo(1);
    }

    private String name() {
        return owner.queryForObject("SELECT display_name FROM user_account", String.class);
    }

    private void assertNothingHappened() {
        assertThat(name()).isEqualTo("old");
        assertThat(owner.queryForObject("SELECT count(*) FROM audit_log", Integer.class))
                .isZero();
    }
}
