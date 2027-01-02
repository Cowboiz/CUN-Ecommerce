package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.cun.fixture.ApplicationStart;
import com.cun.fixture.TestDatabase;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

/** The tables of V2 in a real PostgreSQL, without Hibernate: constraints, rights of cun_app, and the way from V1. */
@Tag("database")
@SpringBootTest
class AccountSchemaTests {

    static final String PERMISSION_DENIED = "42501";
    static final String AN = "'0193f0a1-0000-7000-8000-000000000001'";

    /** All rights of cun_app on tables that belong to CUN. A new table must be added here on purpose. */
    static final List<String> RIGHTS = List.of(
            "address DELETE",
            "address SELECT",
            // An address never changes its ID, owner or creation.
            "address.is_default INSERT",
            "address.is_default UPDATE",
            "address.phone INSERT",
            "address.phone UPDATE",
            "address.province INSERT",
            "address.province UPDATE",
            "address.recipient INSERT",
            "address.recipient UPDATE",
            "address.street INSERT",
            "address.street UPDATE",
            "address.updated_at UPDATE",
            "address.user_id INSERT",
            "address.ward INSERT",
            "address.ward UPDATE",
            "audit_log SELECT",
            // Not id and created_at: the application cannot write an entry for another time.
            "audit_log.action INSERT",
            "audit_log.actor_id INSERT",
            "audit_log.actor_type INSERT",
            "audit_log.correlation_id INSERT",
            "audit_log.details INSERT",
            "audit_log.target_id INSERT",
            "audit_log.target_type INSERT",
            "auth_throttle DELETE",
            "auth_throttle INSERT",
            "auth_throttle SELECT",
            "auth_throttle UPDATE",
            "password_reset_token DELETE",
            "password_reset_token SELECT",
            // A link never changes its account, hash or end.
            "password_reset_token.expires_at INSERT",
            "password_reset_token.token_hash INSERT",
            "password_reset_token.used_at UPDATE",
            "password_reset_token.user_id INSERT",
            "shop SELECT",
            "shop.decision_reason UPDATE",
            "shop.description INSERT",
            "shop.description UPDATE",
            "shop.name INSERT",
            "shop.name UPDATE",
            "shop.name_review UPDATE",
            "shop.name_review_reason UPDATE",
            // A shop never changes its ID, owner, slug or creation, and is never deleted.
            "shop.owner_user_id INSERT",
            "shop.proposed_name UPDATE",
            "shop.review_revision UPDATE",
            "shop.slug INSERT",
            // Only UPDATE: a new shop is always PENDING.
            "shop.status UPDATE",
            "shop.updated_at UPDATE",
            "shop.version UPDATE",
            "shop_history SELECT",
            "shop_history.action INSERT",
            "shop_history.actor_id INSERT",
            "shop_history.from_status INSERT",
            "shop_history.name INSERT",
            "shop_history.reason INSERT",
            "shop_history.review_revision INSERT",
            "shop_history.shop_id INSERT",
            "shop_history.to_status INSERT",
            "spring_session DELETE",
            "spring_session INSERT",
            "spring_session SELECT",
            "spring_session UPDATE",
            "spring_session_attributes INSERT",
            "spring_session_attributes SELECT",
            "user_account INSERT",
            "user_account SELECT",
            // An account never changes its ID, address or creation (V8).
            "user_account.display_name UPDATE",
            "user_account.password_hash UPDATE",
            "user_account.security_version UPDATE",
            "user_account.status UPDATE",
            "user_account.updated_at UPDATE",
            "user_role INSERT",
            "user_role SELECT");

    /** As cun_app. */
    @Autowired
    JdbcTemplate app;

    @Autowired
    Flyway flyway;

    /** As cun_migration, on the connection that TestDatabaseGuard verified. */
    JdbcTemplate owner;

    TransactionTemplate asOwner;

    @DynamicPropertySource
    static void databaseOfThisRun(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @BeforeEach
    void oneAccount() {
        var dataSource = flyway.getConfiguration().getDataSource();
        owner = new JdbcTemplate(dataSource);
        asOwner = new TransactionTemplate(new JdbcTransactionManager(dataSource));
        app.update("INSERT INTO user_account (id, email, password_hash, display_name) VALUES (" + AN
                + ", 'an@example.test', '{bcrypt}invented', 'An')");
        app.update("INSERT INTO user_role (user_id, role) VALUES (" + AN + ", 'CUSTOMER')");
    }

    @AfterEach
    void removeAccounts() {
        owner.execute("TRUNCATE user_account, user_role, password_reset_token, address, shop_history, shop");
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    @Test
    void defaultsAreSafe() {
        assertThat(app.queryForMap("""
                SELECT a.status, a.security_version, a.created_at = a.updated_at AS same_time,
                       a.created_at BETWEEN now() - interval '1 minute' AND now() AS now, r.created_at IS NOT NULL AS role_time
                  FROM user_account a JOIN user_role r ON r.user_id = a.id"""))
                .containsEntry("status", "ACTIVE")
                .containsEntry("security_version", 0)
                .containsEntry("same_time", true)
                .containsEntry("now", true)
                .containsEntry("role_time", true);
    }

    static Stream<Arguments> brokenRules() {
        return Stream.of(
                account("user_account_pkey", "id", AN),
                // Version 4, version 1, and a value that is no version at all.
                account("user_account_id_version", "id", "'0193f0a1-0000-4000-8000-000000000009'"),
                account("user_account_id_version", "id", "'0193f0a1-0000-1000-8000-000000000009'"),
                account("user_account_id_version", "id", "'00000000-0000-0000-0000-000000000000'"),
                account("user_account_email_key", "email", "'an@example.test'"),
                account("user_account_email_normalized", "email", "'An@example.test'"),
                account("user_account_email_normalized", "email", "' an@example.test'"),
                account("user_account_email_normalized", "email", "'an@example.test '"),
                account("user_account_email_normalized", "email", "E'an@example.test\\n'"),
                account("user_account_email_normalized", "email", "'ân@example.test'"),
                account("user_account_email_normalized", "email", "''"),
                account("user_account_email_length", "email", "repeat('a', 255)"),
                account("user_account_email_not_null", "email", "NULL"),
                account("user_account_password_hash_encoded", "password_hash", "'a password without hash'"),
                account("user_account_password_hash_encoded", "password_hash", "'{noop}a password'"),
                account("user_account_password_hash_encoded", "password_hash", "'{bcrypt}'"),
                account("user_account_password_hash_not_null", "password_hash", "NULL"),
                account("user_account_display_name_length", "display_name", "''"),
                account("user_account_display_name_length", "display_name", "repeat('ế', 101)"),
                account("user_account_display_name_not_null", "display_name", "NULL"),
                account("user_account_status_known", "status", "'DELETED'"),
                account("user_account_status_known", "status", "'active'"),
                account("user_account_status_not_null", "status", "NULL"),
                account("user_account_security_version_not_negative", "security_version", "-1"),
                account("user_account_security_version_not_null", "security_version", "NULL"),
                account("user_account_created_at_not_null", "created_at", "NULL"),
                account("user_account_updated_at_not_null", "updated_at", "NULL"),
                role("user_role_role_known", AN, "'OWNER'"),
                role("user_role_pkey", AN, "'CUSTOMER'"),
                role("user_role_user_id_fkey", "'0193f0a1-0000-7000-8000-000000000404'", "'CUSTOMER'"),
                grant("user_role_grant_id_not_null", "NULL"),
                grant("user_role_grant_id_key", "(SELECT grant_id FROM user_role)"));
    }

    private static Arguments grant(String constraint, String value) {
        return Arguments.of(
                "user_role",
                constraint,
                "INSERT INTO user_role (user_id, role, grant_id) VALUES (" + AN + ", 'SELLER', " + value + ")");
    }

    /**
     * Refused because of exactly this constraint. The second half is the counter-check: without the constraint the same
     * row is accepted, so it had no other fault. The removal is undone.
     */
    @ParameterizedTest
    @MethodSource
    void brokenRules(String table, String constraint, String insert) {
        var error = catchThrowableOfType(DataAccessException.class, () -> app.update(insert));

        assertThat(error)
                .hasMessageContaining(
                        "\"" + constraint.replaceFirst("^(user_account|user_role)_.*_not_null$", "$1") + "\"");
        assertThat(((SQLException) error.getMostSpecificCause()).getSQLState()).startsWith("23");

        asOwner.executeWithoutResult(status -> {
            status.setRollbackOnly();
            owner.execute("ALTER TABLE " + table + " DROP CONSTRAINT " + constraint + " CASCADE");
            assertThat(owner.update(insert)).isEqualTo(1);
        });
        assertThat(app.queryForObject("SELECT count(*) FROM " + table, Integer.class))
                .isEqualTo(1);
    }

    static Stream<Arguments> brokenCounters() {
        return Stream.of(
                Arguments.of("auth_throttle_pkey", "'A', sha256('a'), now(), 1"),
                Arguments.of("auth_throttle_scope_length", "'', sha256('b'), now(), 1"),
                Arguments.of("auth_throttle_scope_length", "repeat('A', 41), sha256('b'), now(), 1"),
                // An address instead of its hash.
                Arguments.of("auth_throttle_key_hash_length", "'A', '203.0.113.7'::bytea, now(), 1"),
                Arguments.of("auth_throttle_attempts_positive", "'A', sha256('b'), now(), 0"));
    }

    @ParameterizedTest
    @MethodSource
    void brokenCounters(String constraint, String values) {
        owner.execute("TRUNCATE auth_throttle");
        app.update("INSERT INTO auth_throttle VALUES ('A', sha256('a'), now(), 1)");
        var insert = "INSERT INTO auth_throttle VALUES (" + values + ")";

        assertThat(catchThrowableOfType(DataAccessException.class, () -> app.update(insert)))
                .hasMessageContaining("\"" + constraint + "\"");
        asOwner.executeWithoutResult(status -> {
            status.setRollbackOnly();
            owner.execute("ALTER TABLE auth_throttle DROP CONSTRAINT " + constraint);
            assertThat(owner.update(insert)).isEqualTo(1);
        });
        assertThat(app.update("DELETE FROM auth_throttle")).isEqualTo(1);
    }

    static Stream<Arguments> brokenLinks() {
        return Stream.of(
                Arguments.of("password_reset_token_token_hash_key", AN + ", sha256('a'), now() + interval '1 hour'"),
                // The token instead of its hash.
                Arguments.of(
                        "password_reset_token_token_hash_length",
                        AN + ", repeat('A', 43)::bytea, now() + interval '1 hour'"),
                Arguments.of("password_reset_token_expires_later", AN + ", sha256('b'), now()"),
                Arguments.of(
                        "password_reset_token_user_id_fkey",
                        "'0193f0a1-0000-7000-8000-000000000404', sha256('b'), now() + interval '1 hour'"));
    }

    @ParameterizedTest
    @MethodSource
    void brokenLinks(String constraint, String values) {
        var insert = "INSERT INTO password_reset_token (user_id, token_hash, expires_at) VALUES (";
        app.update(insert + AN + ", sha256('a'), now() + interval '1 hour')");

        assertThat(catchThrowableOfType(DataAccessException.class, () -> app.update(insert + values + ")")))
                .hasMessageContaining("\"" + constraint + "\"");
        asOwner.executeWithoutResult(status -> {
            status.setRollbackOnly();
            owner.execute("ALTER TABLE password_reset_token DROP CONSTRAINT " + constraint);
            assertThat(owner.update(insert + values + ")")).isEqualTo(1);
        });
        assertThat(app.update("DELETE FROM password_reset_token")).isEqualTo(1);
    }

    private static final String ADDRESS =
            "INSERT INTO address (user_id, recipient, phone, province, ward, street, is_default) VALUES (" + AN + ", ";

    static Stream<Arguments> brokenAddresses() {
        return Stream.of(
                Arguments.of("address_one_default_per_user_idx", "'An', '0912345678', 'A', 'B', 'C', true)"),
                Arguments.of("address_recipient_length", "'', '0912345678', 'A', 'B', 'C', false)"),
                Arguments.of("address_recipient_length", "repeat('ế', 101), '0912345678', 'A', 'B', 'C', false)"),
                Arguments.of("address_province_length", "'An', '0912345678', '', 'B', 'C', false)"),
                Arguments.of("address_ward_length", "'An', '0912345678', 'A', repeat('ế', 101), 'C', false)"),
                Arguments.of("address_street_length", "'An', '0912345678', 'A', 'B', repeat('ế', 201), false)"),
                Arguments.of("address_phone_normalized", "'An', '+84912345678', 'A', 'B', 'C', false)"),
                Arguments.of("address_phone_normalized", "'An', '091234567', 'A', 'B', 'C', false)"),
                Arguments.of("address_phone_normalized", "'An', '0212345678', 'A', 'B', 'C', false)"),
                Arguments.of("address_phone_normalized", "'An', E'0912345678\\n', 'A', 'B', 'C', false)"));
    }

    /** Each value is refused only by the named rule: without it, the same statement works. */
    @ParameterizedTest
    @MethodSource
    void brokenAddresses(String rule, String values) {
        app.update(ADDRESS + "repeat('ế', 100), '02838291234', 'A', 'B', repeat('ế', 200), true)");
        app.update(ADDRESS + "'Same', '0912345678', 'A', 'B', 'C', false)");

        assertThat(catchThrowableOfType(DataAccessException.class, () -> app.update(ADDRESS + values)))
                .hasMessageContaining("\"" + rule + "\"");
        asOwner.executeWithoutResult(status -> {
            status.setRollbackOnly();
            owner.execute(rule.endsWith("_idx") ? "DROP INDEX " + rule : "ALTER TABLE address DROP CONSTRAINT " + rule);
            assertThat(owner.update(ADDRESS + values)).isEqualTo(1);
        });
        assertThat(app.queryForList("SELECT uuid_extract_version(id) FROM address", Integer.class))
                .containsExactly(7, 7);
    }

    @Test
    void addressNeedsAnAccount() {
        assertThat(catchThrowableOfType(
                        DataAccessException.class,
                        () -> app.update((ADDRESS + "'An', '0912345678', 'A', 'B', 'C', true)")
                                .replace(AN, "'0193f0a1-0000-7000-8000-000000000404'"))))
                .hasMessageContaining("\"address_user_id_fkey\"");
    }

    @Test
    void longestAllowedValuesAreAccepted() {
        var insert = (String) account("", "email", "repeat('a', 254)").get()[2];

        assertThat(app.update(insert.replace("'Other'", "repeat('ế', 100)"))).isEqualTo(1);
    }

    @Test
    void applicationHasExactlyTheIntendedRights() {
        assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);

        // The check notices a right that is too wide.
        asOwner.executeWithoutResult(status -> {
            status.setRollbackOnly();
            owner.execute("GRANT DELETE ON user_role TO cun_app");
            owner.execute("GRANT UPDATE (details) ON audit_log TO cun_app");
            assertThat(rights(owner)).contains("user_role DELETE", "audit_log.details UPDATE");
        });
    }

    /** Every column that the table has, so a new one is refused until a migration grants it and this list names it. */
    @Test
    void applicationMayChangeOnlySomeColumnsOfAnAccount() {
        var changed = owner
                .queryForList(
                        "SELECT attname::text FROM pg_attribute WHERE attrelid = 'user_account'::regclass AND attnum > 0"
                                + " AND NOT attisdropped ORDER BY attname",
                        String.class)
                .stream()
                .filter(column -> mayRun("UPDATE user_account SET " + column + " = " + column))
                .toList();

        assertThat(changed)
                .containsExactly("display_name", "password_hash", "security_version", "status", "updated_at");
        // Locking a row needs the right to change at least one column.
        assertThat(mayRun("SELECT id FROM user_account FOR NO KEY UPDATE")).isTrue();
        assertThat(mayRun("SELECT id FROM user_account FOR UPDATE")).isTrue();
    }

    private boolean mayRun(String statement) {
        try {
            app.execute(statement);
            return true;
        } catch (DataAccessException error) {
            assertThat(((SQLException) error.getMostSpecificCause()).getSQLState())
                    .as(statement)
                    .isEqualTo(PERMISSION_DENIED);
            return false;
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "DELETE FROM user_account",
                "UPDATE user_account SET id = uuidv7()",
                "UPDATE user_account SET email = 'other@example.test'",
                "UPDATE user_account SET created_at = now()",
                // One forbidden column is enough.
                "UPDATE user_account SET display_name = 'An', email = 'other@example.test'",
                "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (uuidv7(), 'an@example.test',"
                        + " '{bcrypt}a', 'An') ON CONFLICT (email) DO UPDATE SET email = 'other@example.test'",
                "DELETE FROM user_role",
                "UPDATE user_role SET role = 'ADMIN'",
                "UPDATE user_role SET grant_id = gen_random_uuid()",
                "TRUNCATE user_account CASCADE",
                "TRUNCATE user_role",
                "ALTER TABLE user_account DROP CONSTRAINT user_account_password_hash_encoded",
                "ALTER TABLE user_account DISABLE TRIGGER ALL",
                "ALTER TABLE user_account OWNER TO cun_app",
                "CREATE INDEX forbidden ON user_account (display_name)",
                "DROP TABLE user_role",
                "TRUNCATE auth_throttle",
                "ALTER TABLE auth_throttle DROP CONSTRAINT auth_throttle_attempts_positive",
                "TRUNCATE spring_session CASCADE",
                "ALTER TABLE spring_session ADD COLUMN forbidden int",
                "UPDATE spring_session_attributes SET attribute_bytes = ''",
                "DELETE FROM spring_session_attributes",
                "DROP TABLE spring_session_attributes",
                "UPDATE password_reset_token SET expires_at = now() + interval '1 day'",
                "UPDATE password_reset_token SET user_id = uuidv7()",
                "UPDATE password_reset_token SET token_hash = sha256('a')",
                "INSERT INTO password_reset_token (user_id, token_hash, expires_at, created_at)"
                        + " VALUES (uuidv7(), sha256('a'), now(), now() - interval '1 day')",
                "TRUNCATE password_reset_token",
                "ALTER TABLE password_reset_token DROP CONSTRAINT password_reset_token_user_id_fkey",
                "DROP TABLE password_reset_token",
                "UPDATE address SET user_id = uuidv7()",
                "UPDATE address SET id = uuidv7()",
                "UPDATE address SET created_at = now()",
                "INSERT INTO address (id, user_id, recipient, phone, province, ward, street, is_default)"
                        + " VALUES (uuidv7(), uuidv7(), 'An', '0912345678', 'A', 'B', 'C', true)",
                "TRUNCATE address",
                "ALTER TABLE address DROP CONSTRAINT address_user_id_fkey",
                "DROP INDEX address_one_default_per_user_idx",
                "DROP TABLE address",
                // ID-19
                "UPDATE audit_log SET actor_id = NULL",
                "UPDATE audit_log SET created_at = now()",
                "DELETE FROM audit_log",
                "TRUNCATE audit_log",
                "ALTER TABLE audit_log DROP CONSTRAINT audit_log_actor_complete",
                "ALTER TABLE audit_log DISABLE TRIGGER ALL",
                "ALTER TABLE audit_log OWNER TO cun_app",
                "CREATE RULE forbidden AS ON INSERT TO audit_log DO INSTEAD NOTHING",
                "DROP INDEX audit_log_target_idx",
                "DROP TABLE audit_log",
                "INSERT INTO audit_log (created_at, actor_type, action, target_type, target_id, details)"
                        + " VALUES (now() - interval '1 year', 'COMMAND', 'PASSWORD_RESET', 'ACCOUNT', uuidv7(), '{}')",
                "INSERT INTO audit_log (id, actor_type, action, target_type, target_id, details)"
                        + " VALUES (uuidv7(), 'COMMAND', 'PASSWORD_RESET', 'ACCOUNT', uuidv7(), '{}')"
            })
    void applicationMayNotRun(String sql) {
        var error = catchThrowableOfType(DataAccessException.class, () -> app.execute(sql));

        assertThat(error).as(sql).isNotNull();
        assertThat(((SQLException) error.getMostSpecificCause()).getSQLState()).isEqualTo(PERMISSION_DENIED);
        assertThat(app.queryForList("SELECT role FROM user_role", String.class)).containsExactly("CUSTOMER");
    }

    /** From nothing to V1, the state after M1, and from there to now. Then once more, which must do nothing. */
    @Test
    void databaseOfM1CanBeUpgraded() {
        try {
            owner.queryForList("SELECT tablename FROM pg_tables WHERE schemaname = 'cun'", String.class)
                    .forEach(table -> owner.execute("DROP TABLE " + table + " CASCADE"));
            owner.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA cun REVOKE SELECT ON TABLES FROM cun_app");
            owner.execute("REVOKE USAGE ON SCHEMA cun FROM cun_app");

            var m1 = Flyway.configure()
                    .configuration(flyway.getConfiguration())
                    .target("1")
                    .load();
            assertThat(m1.migrate().migrationsExecuted).isEqualTo(1);
            assertThat(owner.queryForList("SELECT tablename FROM pg_tables WHERE schemaname = 'cun'", String.class))
                    .containsExactly("flyway_schema_history");
        } finally {
            assertThat(flyway.migrate().migrationsExecuted).isPositive();
        }
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThatCode(flyway::validate).doesNotThrowAnyException();
        assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);
        oneAccount();
    }

    /** The tables must be those that the library in use expects. A new version of it can need a migration. */
    @Test
    void sessionTablesAreThoseOfTheLibrary() throws Exception {
        var library = new ClassPathResource("org/springframework/session/jdbc/schema-postgresql.sql");
        var migration = new ClassPathResource("db/migration/V4__create_sessions.sql");

        assertThat(migration.getContentAsString(StandardCharsets.UTF_8))
                .containsIgnoringWhitespaces(library.getContentAsString(StandardCharsets.UTF_8));
    }

    /** From the state of M2-02, with data. Then the application of M2-02 again, which does not know V4. */
    @Test
    void databaseOfRegistrationCanBeUpgradedAndTheApplicationRolledBack(@TempDir Path older) throws Exception {
        owner.execute("DROP TABLE spring_session, spring_session_attributes, audit_log, password_reset_token, address");
        owner.update("DELETE FROM flyway_schema_history WHERE version IN ('4', '5', '6', '7', '8', '9', '10')");
        // What V8 took away. Without this, the state would be newer than the history says.
        owner.execute("GRANT UPDATE ON user_account TO cun_app");
        withoutGrants();
        app.update("INSERT INTO auth_throttle VALUES ('A', sha256('a'), now(), 1)");
        var before = owner.queryForMap("SELECT a.*, r.role FROM user_account a JOIN user_role r ON r.user_id = a.id");

        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(7);

        assertThat(owner.queryForMap("SELECT a.*, r.role FROM user_account a JOIN user_role r ON r.user_id = a.id"))
                .isEqualTo(before);
        assertThat(app.update("DELETE FROM auth_throttle")).isEqualTo(1);
        assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);
        assertThat(flyway.migrate().migrationsExecuted).isZero();

        assertThatCode(() -> startOlder(older, "[123]", 10)).doesNotThrowAnyException();
    }

    /** From the state of M2-03, with somebody logged in. Then the migrations of M2-03 again, which do not know V5. */
    @Test
    void databaseOfLoginCanBeUpgradedAndTheApplicationRolledBack(@TempDir Path older) {
        owner.execute("DROP TABLE audit_log, password_reset_token, address");
        owner.update("DELETE FROM flyway_schema_history WHERE version IN ('5', '6', '7', '8', '9', '10')");
        owner.execute("GRANT UPDATE ON user_account TO cun_app");
        withoutGrants();
        app.update("INSERT INTO spring_session VALUES (uuidv7(), uuidv7(), 1, 1, 1, 1, NULL)");
        var before = List.of(content("user_account"), roles(), content("spring_session"));

        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(6);

        assertThat(List.of(content("user_account"), roles(), content("spring_session")))
                .isEqualTo(before);
        assertThat(app.update("DELETE FROM spring_session")).isEqualTo(1);
        assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);
        assertThatCode(() -> startOlder(older, "[1234]", 10)).doesNotThrowAnyException();
    }

    /** From the state of M2-04, with an entry in the audit log. Then the migrations of M2-04 again, which do not know V6. */
    @Test
    void databaseOfAuditCanBeUpgradedAndTheApplicationRolledBack(@TempDir Path older) {
        owner.execute("DROP TABLE password_reset_token, address");
        owner.update("DELETE FROM flyway_schema_history WHERE version IN ('6', '7', '8', '9', '10')");
        owner.execute("GRANT UPDATE ON user_account TO cun_app");
        withoutGrants();
        app.update("INSERT INTO audit_log (actor_type, action, target_type, target_id, details)"
                + " VALUES ('COMMAND', 'PASSWORD_RESET', 'ACCOUNT', " + AN + ", '{}')");
        try {
            var before = List.of(content("user_account"), roles(), content("audit_log"));

            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(5);

            assertThat(List.of(content("user_account"), roles(), content("audit_log")))
                    .isEqualTo(before);
            assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);
            assertThat(flyway.migrate().migrationsExecuted).isZero();
            assertThatCode(() -> startOlder(older, "[12345]", 10)).doesNotThrowAnyException();
        } finally {
            owner.execute("TRUNCATE audit_log");
        }
    }

    /** From the state of M2-05, with a link. Then the migrations of M2-05 again, which do not know V7 and its content. */
    @Test
    void databaseOfPasswordResetCanBeUpgradedAndTheApplicationRolledBack(@TempDir Path older) {
        owner.execute("DROP TABLE address");
        owner.update("DELETE FROM flyway_schema_history WHERE version IN ('7', '8', '9', '10')");
        owner.execute("GRANT UPDATE ON user_account TO cun_app");
        withoutGrants();
        app.update("INSERT INTO password_reset_token (user_id, token_hash, expires_at) VALUES (" + AN
                + ", sha256('a'), now() + interval '1 hour')");
        // As text, because two equal arrays of bytes are not equal in Java.
        var links = "SELECT t::text FROM password_reset_token t";
        var before = List.of(content("user_account"), roles(), owner.queryForList(links));

        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(4);

        assertThat(List.of(content("user_account"), roles(), owner.queryForList(links)))
                .isEqualTo(before);
        assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        app.update(ADDRESS + "'An', '0912345678', 'A', 'B', 'C', true)");
        assertThatCode(() -> startOlder(older, "[123456]", 10)).doesNotThrowAnyException();
        assertThat(content("address")).hasSize(1);
    }

    /** From the state of M2-07, where the right was too wide. Then the migrations of M2-07 again, which do not know V8. */
    @Test
    void databaseWithTooWideRightsCanBeUpgradedAndTheApplicationRolledBack(@TempDir Path older) {
        owner.update("DELETE FROM flyway_schema_history WHERE version IN ('8', '9', '10')");
        owner.execute("GRANT UPDATE ON user_account TO cun_app");
        withoutGrants();
        assertThat(mayRun("UPDATE user_account SET created_at = created_at")).isTrue();
        var before = List.of(content("user_account"), roles());

        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(3);

        assertThat(List.of(content("user_account"), roles())).isEqualTo(before);
        assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThatCode(() -> startOlder(older, "[1234567]", 10)).doesNotThrowAnyException();
    }

    /** From the state of M2, with everything it can have. Then the migrations of M2 again, which do not know V9. */
    @Test
    void databaseOfM2CanBeUpgradedAndTheApplicationRolledBack(@TempDir Path older) {
        owner.update("DELETE FROM flyway_schema_history WHERE version IN ('9', '10')");
        withoutGrants();
        var session = "'0193f0a1-0000-7000-8000-00000000000a'";
        for (var statement : List.of(
                "INSERT INTO user_account (id, email, password_hash, display_name, security_version)"
                        + " VALUES (uuidv7(), 'admin@example.test', '{bcrypt}invented', 'Admin', 3)",
                "INSERT INTO user_role (user_id, role) SELECT id, role FROM user_account,"
                        + " unnest(ARRAY['CUSTOMER', 'ADMIN']) AS role WHERE security_version = 3",
                "INSERT INTO spring_session VALUES (" + session + ", 'a', 1, 1, 1, 1, NULL)",
                "INSERT INTO spring_session_attributes VALUES (" + session + ", 'accountId', '')",
                "INSERT INTO audit_log (actor_type, action, target_type, target_id, details)"
                        + " VALUES ('COMMAND', 'ROLE_GRANTED', 'ACCOUNT', " + AN + ", '{\"role\": \"ADMIN\"}')",
                ADDRESS + "'An', '0912345678', 'A', 'B', 'C', true)")) {
            assertThat(app.update(statement)).as(statement).isPositive();
        }
        try {
            var before = everything();

            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(2);

            assertThat(everything()).isEqualTo(before);
            assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);
            var grants = owner.queryForList("SELECT grant_id FROM user_role", UUID.class);
            assertThat(grants).hasSize(3).doesNotContainNull().doesNotHaveDuplicates();
            // Once more: nothing happens, and no role gets another grant.
            assertThat(flyway.migrate().migrationsExecuted).isZero();
            assertThat(owner.queryForList("SELECT grant_id FROM user_role", UUID.class))
                    .isEqualTo(grants);
            assertThatCode(() -> startOlder(older, "[1-8]", 10)).doesNotThrowAnyException();
            // The statement of M2 and of now: the database makes the grant.
            app.update("INSERT INTO user_role (user_id, role) VALUES (" + AN + ", 'SELLER')");
            assertThat(owner.queryForObject("SELECT count(DISTINCT grant_id) FROM user_role", Integer.class))
                    .isEqualTo(4);
        } finally {
            owner.execute("TRUNCATE audit_log, spring_session CASCADE");
        }
    }

    /** From the state of M3-01, with a seller and a session. Then the migrations of M3-01 again, which do not know V10. */
    @Test
    void databaseBeforeShopsCanBeUpgradedAndTheApplicationRolledBack(@TempDir Path older) {
        owner.update("DELETE FROM flyway_schema_history WHERE version = '10'");
        owner.execute("DROP TABLE shop_history, shop");
        var names =
                "ALTER TABLE audit_log DROP CONSTRAINT audit_log_action_known, DROP CONSTRAINT audit_log_target_type_known";
        owner.execute(names);
        owner.execute("ALTER TABLE audit_log"
                + " ADD CONSTRAINT audit_log_action_known CHECK (action IN ('PASSWORD_CHANGED', 'PASSWORD_RESET', 'ROLE_GRANTED')),"
                + " ADD CONSTRAINT audit_log_target_type_known CHECK (target_type IN ('ACCOUNT'))");
        var session = "'0193f0a1-0000-7000-8000-00000000000a'";
        for (var statement : List.of(
                "INSERT INTO user_role (user_id, role) VALUES (" + AN + ", 'SELLER')",
                "INSERT INTO spring_session VALUES (" + session + ", 'a', 1, 1, 1, 1, NULL)",
                "INSERT INTO spring_session_attributes VALUES (" + session + ", 'sellerGrant', 'x')",
                "INSERT INTO audit_log (actor_type, action, target_type, target_id, details)"
                        + " VALUES ('COMMAND', 'ROLE_GRANTED', 'ACCOUNT', " + AN + ", '{}')",
                ADDRESS + "'An', '0912345678', 'A', 'B', 'C', true)")) {
            assertThat(app.update(statement)).as(statement).isEqualTo(1);
        }
        try {
            var grants = owner.queryForList("SELECT grant_id FROM user_role ORDER BY role", UUID.class);
            var before = everything();

            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);

            assertThat(everything()).isEqualTo(before);
            assertThat(owner.queryForList("SELECT grant_id FROM user_role ORDER BY role", UUID.class))
                    .isEqualTo(grants);
            assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);
            assertThat(flyway.migrate().migrationsExecuted).isZero();
            assertThat(app.update("INSERT INTO shop (owner_user_id, slug, name, description) VALUES (" + AN
                            + ", 'shop', 'Shop', '')"))
                    .isEqualTo(1);
            assertThatCode(() -> startOlder(older, "[1-9]", 10)).doesNotThrowAnyException();
            assertThat(content("shop")).hasSize(1);
        } finally {
            owner.execute("TRUNCATE audit_log, spring_session CASCADE");
        }
    }

    /** As text, because two equal arrays of bytes are not equal in Java. */
    private List<Object> everything() {
        var found = new ArrayList<Object>(List.of(roles()));
        for (var table :
                List.of("user_account", "spring_session", "spring_session_attributes", "audit_log", "address")) {
            found.add(owner.queryForList("SELECT t::text FROM " + table + " t ORDER BY 1", String.class));
        }
        return found;
    }

    /** What V10 and V9 added. V10 itself replaces the names of the audit log. */
    private void withoutGrants() {
        owner.execute("DROP TABLE shop_history, shop");
        owner.execute("ALTER TABLE user_role DROP COLUMN grant_id");
    }

    /** Without the grant, which exists only since V9. */
    private List<Map<String, Object>> roles() {
        return owner.queryForList("SELECT user_id, role, created_at FROM user_role ORDER BY user_id, role");
    }

    private List<Map<String, Object>> content(String table) {
        return owner.queryForList("SELECT * FROM " + table);
    }

    /** What Flyway does when an application starts that has only the given migrations. */
    private void startOlder(Path directory, String versions, int applied) throws Exception {
        for (var file : new PathMatchingResourcePatternResolver()
                .getResources("classpath:db/migration/V" + versions + "__*.sql")) {
            Files.write(directory.resolve(file.getFilename()), file.getContentAsByteArray());
        }
        var previous = Flyway.configure()
                .configuration(flyway.getConfiguration())
                .locations("filesystem:" + directory)
                .load();
        assertThat(previous.info().applied()).hasSize(applied);
        assertThatCode(previous::validate).doesNotThrowAnyException();
        assertThat(previous.migrate().migrationsExecuted).isZero();
    }

    @Test
    void hibernateRefusesATableThatDoesNotMatch() {
        owner.execute("ALTER TABLE user_account RENAME COLUMN display_name TO full_name");
        try {
            assertThat(ApplicationStart.errorWith(TestDatabase.settings()))
                    .hasStackTraceContaining("missing column [display_name] in table [user_account]");
        } finally {
            owner.execute("ALTER TABLE user_account RENAME COLUMN full_name TO display_name");
        }
    }

    private static List<String> rights(JdbcTemplate connection) {
        // The second half finds rights on single columns.
        return connection.queryForList("""
                SELECT c.relname || ' ' || p.name AS found
                  FROM pg_class c,
                       unnest(ARRAY['SELECT','INSERT','UPDATE','DELETE','TRUNCATE','REFERENCES','TRIGGER','MAINTAIN']) AS p (name)
                 WHERE c.relnamespace = 'cun'::regnamespace AND c.relkind IN ('r', 'p', 'v', 'm')
                   AND has_table_privilege('cun_app', c.oid, p.name)
                UNION ALL
                SELECT c.relname || '.' || a.attname || ' ' || p.name
                  FROM pg_class c JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped,
                       unnest(ARRAY['SELECT','INSERT','UPDATE','REFERENCES']) AS p (name)
                 WHERE c.relnamespace = 'cun'::regnamespace AND c.relkind IN ('r', 'p', 'v', 'm')
                   AND NOT has_table_privilege('cun_app', c.oid, p.name)
                   AND has_column_privilege('cun_app', c.oid, a.attnum, p.name)
                 ORDER BY 1""", String.class);
    }

    /** A complete second account with one value replaced. */
    private static Arguments account(String constraint, String column, String value) {
        var columns = List.of(
                "id",
                "email",
                "password_hash",
                "display_name",
                "status",
                "security_version",
                "created_at",
                "updated_at");
        var values = List.of(
                "'0193f0a1-0000-7000-8000-000000000002'",
                "'other@example.test'",
                "'{bcrypt}invented'",
                "'Other'",
                "'ACTIVE'",
                "0",
                "now()",
                "now()");
        var changed = new java.util.ArrayList<>(values);
        changed.set(columns.indexOf(column), value);
        return Arguments.of(
                "user_account",
                constraint,
                "INSERT INTO user_account (" + String.join(", ", columns) + ") VALUES (" + String.join(", ", changed)
                        + ")");
    }

    private static Arguments role(String constraint, String user, String role) {
        return Arguments.of(
                "user_role", constraint, "INSERT INTO user_role (user_id, role) VALUES (" + user + ", " + role + ")");
    }
}
