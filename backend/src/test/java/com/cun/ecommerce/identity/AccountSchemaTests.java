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
import java.util.List;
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
            "auth_throttle DELETE",
            "auth_throttle INSERT",
            "auth_throttle SELECT",
            "auth_throttle UPDATE",
            "spring_session DELETE",
            "spring_session INSERT",
            "spring_session SELECT",
            "spring_session UPDATE",
            "spring_session_attributes INSERT",
            "spring_session_attributes SELECT",
            "user_account INSERT",
            "user_account SELECT",
            "user_account UPDATE",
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
        owner.execute("TRUNCATE user_account, user_role");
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
                role("user_role_user_id_fkey", "'0193f0a1-0000-7000-8000-000000000404'", "'CUSTOMER'"));
    }

    /**
     * Refused because of exactly this constraint. The second half is the counter-check: without the constraint the same
     * row is accepted, so it had no other fault. The removal is undone.
     */
    @ParameterizedTest
    @MethodSource
    void brokenRules(String table, String constraint, String insert) {
        var error = catchThrowableOfType(DataAccessException.class, () -> app.update(insert));

        assertThat(error).hasMessageContaining("\"" + constraint.replaceFirst(".*_not_null$", "user_account") + "\"");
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
            assertThat(rights(owner)).contains("user_role DELETE");
        });
    }

    @Test
    void applicationMayChangeAnAccount() {
        assertThat(app.update("UPDATE user_account SET display_name = 'Bình' WHERE id = " + AN))
                .isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "DELETE FROM user_account",
                "DELETE FROM user_role",
                "UPDATE user_role SET role = 'ADMIN'",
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
                "DROP TABLE spring_session_attributes"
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
        owner.execute("DROP TABLE spring_session, spring_session_attributes");
        owner.update("DELETE FROM flyway_schema_history WHERE version = '4'");
        app.update("INSERT INTO auth_throttle VALUES ('A', sha256('a'), now(), 1)");
        var before = owner.queryForMap("SELECT a.*, r.role FROM user_account a JOIN user_role r ON r.user_id = a.id");

        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);

        assertThat(owner.queryForMap("SELECT a.*, r.role FROM user_account a JOIN user_role r ON r.user_id = a.id"))
                .isEqualTo(before);
        assertThat(app.update("DELETE FROM auth_throttle")).isEqualTo(1);
        assertThat(rights(app)).containsExactlyElementsOf(RIGHTS);
        assertThat(flyway.migrate().migrationsExecuted).isZero();

        for (var file :
                new PathMatchingResourcePatternResolver().getResources("classpath:db/migration/V[123]__*.sql")) {
            Files.write(older.resolve(file.getFilename()), file.getContentAsByteArray());
        }
        var previous = Flyway.configure()
                .configuration(flyway.getConfiguration())
                .locations("filesystem:" + older)
                .load();
        assertThat(previous.info().applied()).hasSize(4);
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
        return connection.queryForList("""
                SELECT c.relname || ' ' || p.name
                  FROM pg_class c,
                       unnest(ARRAY['SELECT','INSERT','UPDATE','DELETE','TRUNCATE','REFERENCES','TRIGGER','MAINTAIN']) AS p (name)
                 WHERE c.relnamespace = 'cun'::regnamespace AND c.relkind IN ('r', 'p', 'v', 'm')
                   AND has_table_privilege('cun_app', c.oid, p.name)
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
