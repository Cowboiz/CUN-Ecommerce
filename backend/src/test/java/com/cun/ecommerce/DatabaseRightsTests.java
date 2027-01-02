package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.TestDatabase;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Who has which right, read from the lists of PostgreSQL: all roles, PUBLIC, rights that can be passed on, and the rights of
 * future tables. The rights of cun_app on each table are in AccountSchemaTests, statements that must fail there and in
 * DatabaseFoundationTests.
 */
@Tag("database")
@SpringBootTest
class DatabaseRightsTests {

    /** Rights that somebody has without being the owner. */
    private static final String GRANTS = """
            SELECT place || ' ' || CASE r.grantee WHEN 0 THEN 'PUBLIC' ELSE r.grantee::regrole::text END || ' ' || r.privilege_type
                   || CASE WHEN r.is_grantable THEN ' WITH GRANT OPTION' ELSE '' END
              FROM (%s) AS object (place, owner, rights), aclexplode(rights) AS r
             WHERE r.grantee <> owner
             ORDER BY 1""";

    /** As cun_app. */
    @Autowired
    JdbcTemplate app;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    Flyway flyway;

    /** As cun_migration, on the connection that TestDatabaseGuard verified. */
    JdbcTemplate owner;

    @DynamicPropertySource
    static void databaseOfThisRun(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @BeforeEach
    void connect() {
        owner = new JdbcTemplate(flyway.getConfiguration().getDataSource());
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    private static List<String> grants(JdbcTemplate connection, String objects) {
        return connection.queryForList(GRANTS.formatted(objects), String.class);
    }

    /** Without a list of its own, an object has the rights that PostgreSQL gives by default. */
    private static List<String> onDatabases(JdbcTemplate connection) {
        return grants(connection, """
                SELECT datname, datdba, coalesce(datacl, acldefault('d', datdba))
                  FROM pg_database WHERE datname IN ('cun', 'postgres', 'template1')""");
    }

    private static List<String> onSchemas(JdbcTemplate connection) {
        return grants(connection, """
                SELECT nspname, nspowner, coalesce(nspacl, acldefault('n', nspowner))
                  FROM pg_namespace WHERE nspname NOT LIKE 'pg\\_%' AND nspname <> 'information_schema'""");
    }

    private static List<String> onTablesForOthers(JdbcTemplate connection) {
        return grants(connection, """
                        SELECT relname::text, relowner, coalesce(relacl, acldefault('r', relowner))
                          FROM pg_class WHERE relnamespace = 'cun'::regnamespace AND relkind IN ('r', 'p', 'v', 'm')
                        UNION ALL
                        SELECT relname || '.' || attname, relowner, attacl
                          FROM pg_class JOIN pg_attribute ON attrelid = pg_class.oid
                         WHERE relnamespace = 'cun'::regnamespace AND attacl IS NOT NULL""").stream()
                .filter(grant -> !grant.matches("\\S+ cun_app [A-Z]+"))
                .toList();
    }

    private static List<String> onFutureObjects(JdbcTemplate connection) {
        return grants(connection, """
                SELECT concat_ws(' ', defaclrole::regrole, nspname, defaclobjtype), defaclrole, defaclacl
                  FROM pg_default_acl LEFT JOIN pg_namespace n ON n.oid = defaclnamespace""");
    }

    @Test
    void onlyTheThreeRolesExistAndNoneInheritsFromAnother() {
        assertThat(app.queryForList("""
                SELECT concat_ws(' ', rolname, CASE WHEN rolsuper THEN 'SUPERUSER' END,
                                 CASE WHEN rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls THEN 'SPECIAL' END)
                  FROM pg_roles WHERE rolname NOT LIKE 'pg\\_%' ORDER BY 1""", String.class))
                // The administrator can do everything, also change the audit log. The application never gets its
                // password.
                .containsExactly("cun_admin SUPERUSER SPECIAL", "cun_app", "cun_migration");
        assertThat(app.queryForList(
                        "SELECT member::regrole::text FROM pg_auth_members WHERE member::regrole::text NOT LIKE 'pg\\_%'",
                        String.class))
                .isEmpty();
    }

    @Test
    void databasesAndSchemasAreClosedForEverybodyElse() {
        assertThat(onDatabases(app)).containsExactly("cun cun_app CONNECT", "cun cun_migration CONNECT");
        assertThat(onSchemas(app)).containsExactly("cun cun_app USAGE");
        // Nothing that would run with the rights of its owner, and nothing without a rule in these tests.
        assertThat(app.queryForList(
                        "SELECT proname::text FROM pg_proc WHERE pronamespace = 'cun'::regnamespace", String.class))
                .isEmpty();
        assertThat(app.queryForList(
                        "SELECT relname::text FROM pg_class WHERE relnamespace = 'cun'::regnamespace AND relkind NOT IN ('r', 'i')",
                        String.class))
                .isEmpty();
    }

    @Test
    void onlyTheApplicationHasRightsOnTablesAndCannotPassThemOn() {
        assertThat(onTablesForOthers(app)).isEmpty();
        assertThat(onFutureObjects(app)).containsExactly("cun_migration cun r cun_app SELECT");
        // PUBLIC lost the right on future functions: the list exists and names only the owner.
        assertThat(app.queryForList(
                        "SELECT defaclacl::text FROM pg_default_acl WHERE defaclobjtype = 'f'", String.class))
                .containsExactly("{cun_migration=X/cun_migration}");
    }

    /** The lists above notice what a wrong migration could do. */
    @Test
    void searchNoticesRightsThatAreTooWide() {
        new TransactionTemplate(new JdbcTransactionManager(owner.getDataSource())).executeWithoutResult(status -> {
            status.setRollbackOnly();
            owner.execute("GRANT SELECT ON address TO PUBLIC");
            owner.execute("GRANT UPDATE (user_id) ON address TO cun_app WITH GRANT OPTION");
            owner.execute("GRANT CREATE ON SCHEMA cun TO cun_app");
            owner.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA cun GRANT DELETE ON TABLES TO cun_app");

            assertThat(onTablesForOthers(owner))
                    .containsExactly("address PUBLIC SELECT", "address.user_id cun_app UPDATE WITH GRANT OPTION");
            assertThat(onSchemas(owner)).contains("cun cun_app CREATE");
            assertThat(onFutureObjects(owner)).contains("cun_migration cun r cun_app DELETE");
        });
    }

    /** The other side of the statements that must fail: what the application needs does work, as cun_app. */
    @Test
    void applicationCanDoItsWork() {
        undone(() -> {
            var account = "'0193f0a1-0000-7000-8000-000000000001'";
            for (var sql : List.of(
                    "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (" + account
                            + ", 'an@example.test', '{bcrypt}invented', 'An')",
                    "UPDATE user_account SET display_name = 'Bình', updated_at = now() WHERE id = " + account,
                    "UPDATE user_account SET password_hash = '{bcrypt}new', status = 'LOCKED',"
                            + " security_version = security_version + 1 WHERE id = " + account,
                    "INSERT INTO user_role (user_id, role) VALUES (" + account + ", 'CUSTOMER')",
                    "INSERT INTO auth_throttle VALUES ('A', sha256('a'), now(), 1)",
                    "UPDATE auth_throttle SET attempts = 2 WHERE scope = 'A'",
                    "DELETE FROM auth_throttle WHERE scope = 'A'",
                    "INSERT INTO spring_session VALUES (" + account + ", 'a', 1, 1, 1, 1, NULL)",
                    "INSERT INTO spring_session_attributes VALUES (" + account + ", 'a', '')",
                    "UPDATE spring_session SET last_access_time = 2 WHERE session_id = 'a'",
                    // Also removes the attributes, on which cun_app has no right to delete.
                    "DELETE FROM spring_session WHERE session_id = 'a'",
                    "INSERT INTO password_reset_token (user_id, token_hash, expires_at) VALUES (" + account
                            + ", sha256('a'), now() + interval '1 hour')",
                    "UPDATE password_reset_token SET used_at = now() WHERE user_id = " + account,
                    "DELETE FROM password_reset_token WHERE user_id = " + account,
                    "INSERT INTO address (user_id, recipient, phone, province, ward, street, is_default) VALUES ("
                            + account + ", 'An', '0912345678', 'A', 'B', 'C', true)",
                    "UPDATE address SET street = 'D', updated_at = now() WHERE user_id = " + account,
                    "DELETE FROM address WHERE user_id = " + account,
                    "INSERT INTO shop (owner_user_id, slug, name, description) VALUES (" + account
                            + ", 'shop', 'Shop', '')",
                    "UPDATE shop SET status = 'REJECTED', decision_reason = 'Ten characters', version = 1, updated_at = now()",
                    "UPDATE shop SET status = 'PENDING', decision_reason = NULL, name = 'Other', description = 'Text',"
                            + " review_revision = 2 WHERE owner_user_id = " + account,
                    "UPDATE shop SET status = 'ACTIVE', proposed_name = 'Third', name_review = 'REJECTED',"
                            + " name_review_reason = 'Ten characters'",
                    "INSERT INTO shop_history (shop_id, action, to_status, review_revision, name, actor_id)"
                            + " SELECT id, 'APPLIED', 'PENDING', 1, 'Shop', owner_user_id FROM shop",
                    "INSERT INTO shop_history (shop_id, action, from_status, to_status, review_revision, reason, actor_id)"
                            + " SELECT id, 'REJECTED', 'PENDING', 'REJECTED', 1, 'Ten characters', owner_user_id FROM shop",
                    "INSERT INTO audit_log (actor_type, action, target_type, target_id, details)"
                            + " VALUES ('COMMAND', 'SHOP_APPROVED', 'SHOP', " + account + ", '{}')",
                    "INSERT INTO audit_log (actor_type, action, target_type, target_id, details)"
                            + " VALUES ('COMMAND', 'PASSWORD_RESET', 'ACCOUNT', " + account + ", '{}')")) {
                assertThat(app.update(sql)).as(sql).isEqualTo(1);
            }
            assertThat(app.queryForObject("SELECT count(*) FROM spring_session_attributes", Integer.class))
                    .isZero();
        });
    }

    /**
     * A known limit, not a goal (M2_PRIVACY_VERIFICATION.md). If this fails, the rights are better than documented: update the
     * document.
     */
    @Test
    void whatTheApplicationCouldDoWithoutNeedingIt() {
        // PostgreSQL lets every role change its own password. Undone here.
        undone(() -> app.execute("ALTER ROLE cun_app PASSWORD 'invented'"));
    }

    private void undone(Runnable action) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            status.setRollbackOnly();
            action.run();
        });
    }
}
