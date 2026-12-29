package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.cun.fixture.ApplicationStart;
import com.cun.fixture.MissingTableConfiguration;
import com.cun.fixture.TestDatabase;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Runs against a real, disposable PostgreSQL. Some statements would destroy data if a privilege were wrong, so
 * TestDatabaseGuard refuses every other database.
 */
@Tag("database")
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class DatabaseFoundationTests {

    static final String PERMISSION_DENIED = "42501";

    @Autowired
    DataSource application;

    @Autowired
    Flyway flyway;

    @Value("${spring.datasource.password}")
    String applicationPassword;

    @Value("${spring.flyway.password}")
    String migrationPassword;

    @LocalServerPort
    int port;

    @DynamicPropertySource
    static void databaseOfThisRun(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    @Test
    void administratorPasswordIsNotNeededAndNotPresent(@Autowired Environment environment) {
        assertThat(environment.containsProperty("CUN_DB_ADMIN_PASSWORD")).isFalse();
    }

    @Test
    void migrationsRanOnceAsTheMigrationRole() throws SQLException {
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        try (var migration = connectAsMigration()) {
            assertThat(
                            query(
                                    migration,
                                    "SELECT version || ' ' || success || ' ' || installed_by FROM flyway_schema_history ORDER BY installed_rank"))
                    .hasSize(flyway.info().applied().length)
                    .startsWith("1 true cun_migration")
                    .allMatch(row -> row.endsWith(" true cun_migration"));
        }
    }

    @Test
    void rolesHaveNoSpecialRights() throws SQLException {
        try (var app = application.getConnection()) {
            assertThat(query(app, "SELECT current_user || ' ' || current_schema()"))
                    .containsExactly("cun_app cun");
            assertThat(query(app, """
                            SELECT rolname FROM pg_roles
                             WHERE rolname IN ('cun_app', 'cun_migration')
                               AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)
                             ORDER BY rolname""")).containsExactly("cun_app", "cun_migration");
            assertThat(query(app, """
                            SELECT roleid::regrole::text FROM pg_auth_members
                             WHERE member IN ('cun_app'::regrole, 'cun_migration'::regrole)""")).isEmpty();
        }
    }

    /**
     * As the application sees them. Also with the Compose setup, where the server log itself cannot be read (see
     * PersonalDataInLogsTests).
     */
    @ParameterizedTest
    @CsvSource({
        "log_error_verbosity, terse",
        "log_statement, none",
        "log_min_duration_statement, -1",
        "log_parameter_max_length, -1",
        "log_parameter_max_length_on_error, 0"
    })
    void serverLogShowsNoValues(String setting, String value) throws SQLException {
        try (var app = application.getConnection()) {
            assertThat(query(app, "SHOW " + setting)).containsExactly(value);
        }
    }

    @Test
    void everythingInTheSchemaBelongsToTheMigrationRole() throws SQLException {
        try (var app = application.getConnection()) {
            assertThat(query(app, """
                            SELECT nspowner::regrole::text FROM pg_namespace WHERE nspname = 'cun'
                            UNION SELECT relowner::regrole::text FROM pg_class WHERE relnamespace = 'cun'::regnamespace""")).containsExactly("cun_migration");
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "CREATE TABLE forbidden (id int)",
                "CREATE TABLE public.forbidden (id int)",
                "CREATE TEMPORARY TABLE forbidden (id int)",
                "CREATE SCHEMA forbidden",
                "DROP SCHEMA cun CASCADE",
                "CREATE ROLE forbidden",
                "ALTER ROLE cun_app SUPERUSER",
                "SET ROLE cun_migration",
                "SET ROLE cun_admin",
                "SELECT pg_read_file('/etc/passwd')",
                "COPY (SELECT 1) TO PROGRAM 'true'",
                "SELECT * FROM flyway_schema_history",
                "INSERT INTO flyway_schema_history (installed_rank) VALUES (99)",
                "UPDATE flyway_schema_history SET success = false",
                "DELETE FROM flyway_schema_history",
                "TRUNCATE flyway_schema_history",
                "ALTER TABLE flyway_schema_history ADD COLUMN forbidden int",
                "DROP TABLE flyway_schema_history",
                "CREATE DATABASE forbidden",
                "CREATE FUNCTION forbidden() RETURNS int LANGUAGE sql AS 'SELECT 1'",
                "ALTER ROLE cun_app CREATEROLE",
                "ALTER ROLE cun_migration PASSWORD NULL",
                "GRANT cun_migration TO cun_app",
                "SELECT rolpassword FROM pg_authid",
                // Would bring values into the server log.
                "SET log_error_verbosity = 'default'",
                "SET log_statement = 'all'",
                "ALTER SYSTEM SET log_statement = 'all'",
                // The mark that TestDatabaseGuard trusts.
                "COMMENT ON DATABASE cun IS 'forbidden'"
            })
    void applicationMayNotRun(String sql) throws SQLException {
        try (var app = application.getConnection()) {
            assertDenied(app, sql);
        }
    }

    @Test
    void migrationRoleIsNotAnAdministrator() throws SQLException {
        try (var migration = connectAsMigration()) {
            assertDenied(migration, "CREATE ROLE forbidden");
            assertDenied(migration, "CREATE DATABASE forbidden");
            assertDenied(migration, "COPY (SELECT 1) TO PROGRAM 'true'");
            assertDenied(migration, "SET ROLE cun_admin");
        }
    }

    @Test
    void newTableIsReadOnlyUntilItsMigrationGrantsMore() throws SQLException {
        try (var migration = connectAsMigration();
                var app = application.getConnection()) {
            run(migration, "CREATE TABLE fixture (id int)");
            try {
                assertThat(query(app, "SELECT id::text FROM fixture")).isEmpty();
                assertDenied(app, "INSERT INTO fixture VALUES (1)");

                // The rule for append-only tables, such as the audit log.
                run(migration, "GRANT INSERT ON fixture TO cun_app");
                run(app, "INSERT INTO fixture VALUES (1)");
                assertThat(query(app, "SELECT id::text FROM fixture")).containsExactly("1");
                assertDenied(app, "UPDATE fixture SET id = 2");
                assertDenied(app, "DELETE FROM fixture");
                assertDenied(app, "TRUNCATE fixture");
                assertDenied(app, "ALTER TABLE fixture ADD COLUMN forbidden int");
                assertDenied(app, "DROP TABLE fixture");
            } finally {
                run(migration, "DROP TABLE fixture");
            }
        }
    }

    @Test
    void newFunctionIsNotExecutableByDefault() throws SQLException {
        try (var migration = connectAsMigration();
                var app = application.getConnection()) {
            run(migration, "CREATE FUNCTION fixture() RETURNS int LANGUAGE sql AS 'SELECT 1'");
            try {
                assertDenied(app, "SELECT fixture()");
            } finally {
                run(migration, "DROP FUNCTION fixture()");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"postgres", "template1"})
    void applicationMayNotUseOtherDatabases(String other) throws SQLException {
        String verified;
        try (var app = application.getConnection()) {
            verified = app.getMetaData().getURL();
        }
        assertThat(verified).endsWith("/cun");
        var error = catchThrowable(() -> DriverManager.getConnection(
                        verified.replaceFirst("/cun$", "/" + other), "cun_app", applicationPassword)
                .close());
        assertThat(error).isInstanceOf(SQLException.class);
        assertThat(((SQLException) error).getSQLState()).isEqualTo(PERMISSION_DENIED);
    }

    @Test
    void hibernateReportsAMissingTableAndDoesNotCreateIt() throws SQLException {
        var error = ApplicationStart.errorWith(TestDatabase.settings(), MissingTableConfiguration.class);

        assertThat(error).hasStackTraceContaining("missing table [missing_table]");
        try (var app = application.getConnection()) {
            assertThat(query(app, "SELECT count(*)::text FROM pg_class WHERE relname = 'missing_table'"))
                    .containsExactly("0");
        }
    }

    @ParameterizedTest
    @CsvSource({"spring.datasource.password, cun_app", "spring.flyway.password, cun_migration"})
    void wrongPasswordStopsTheStartWithoutFallback(String property, String role, CapturedOutput output) {
        var settings = new HashMap<>(TestDatabase.settings());
        settings.put(property, "wrongPassword123");
        ApplicationStart.errorWith(settings);

        assertThat(output)
                .contains("password authentication failed for user \"" + role + "\"")
                .doesNotContain("cun_admin", "wrongPassword123", applicationPassword, migrationPassword);
    }

    @Test
    void healthShowsOnlyTheStatus() {
        RestTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build()
                .get()
                .uri("/api/actuator/health")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .isEqualTo("{\"status\":\"UP\"}");
    }

    /** The connection that TestDatabaseGuard verified. The configured address may lead elsewhere. */
    private Connection connectAsMigration() throws SQLException {
        return flyway.getConfiguration().getDataSource().getConnection();
    }

    private static void assertDenied(Connection connection, String sql) {
        var error = catchThrowable(() -> run(connection, sql));
        assertThat(error).as(sql).isInstanceOf(SQLException.class);
        assertThat(((SQLException) error).getSQLState()).as(sql).isEqualTo(PERMISSION_DENIED);
    }

    private static void run(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static List<String> query(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement();
                var rows = statement.executeQuery(sql)) {
            var values = new ArrayList<String>();
            while (rows.next()) {
                values.add(rows.getString(1));
            }
            return values;
        }
    }
}
