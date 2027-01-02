package com.cun.ecommerce.seller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;

/**
 * The tables of V10 themselves (DB-01), with direct SQL and without the service. The complete list of rights and the way from V9
 * are in AccountSchemaTests.
 */
@Tag("database")
class ShopSchemaTests extends ShopTestBase {

    private static final String SHOP = "INSERT INTO shop (owner_user_id, slug, name, description) VALUES (?, ?, ?, ?)";

    private UUID shop;
    private UUID other;

    @BeforeEach
    void oneShop() {
        sql.update(SHOP, account, "shop", "Shop", "");
        shop = sql.queryForObject("SELECT id FROM shop", UUID.class);
        sql.update(
                "INSERT INTO shop_history (shop_id, action, to_status, review_revision, name, actor_id)"
                        + " VALUES (?, 'APPLIED', 'PENDING', 1, 'Shop', ?)",
                shop,
                account);
        other = account("other@example.test", HASH);
    }

    private static String state(DataAccessException error) {
        return ((SQLException) error.getMostSpecificCause()).getSQLState();
    }

    @Test
    void newShopWaits() {
        assertThat(sql.queryForMap("""
                SELECT status, review_revision, version, decision_reason IS NULL AND proposed_name IS NULL AND name_review IS NULL
                       AND name_review_reason IS NULL AS empty, uuid_extract_version(id)::int AS id, created_at = updated_at AS new
                  FROM shop"""))
                .containsEntry("status", "PENDING")
                .containsEntry("review_revision", 1)
                .containsEntry("version", 0L)
                .containsEntry("empty", true)
                .containsEntry("id", 7)
                .containsEntry("new", true);
    }

    /** SH-01 without the application: only the constraint can refuse this. In every state, also with another slug. */
    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "ACTIVE", "REJECTED", "SUSPENDED"})
    void oneShopForEachAccount(String status) {
        decide(account, status);

        var error = catchThrowableOfType(
                DataAccessException.class, () -> sql.update(SHOP, account, "another", "Another", ""));

        assertThat(error).hasMessageContaining("\"shop_owner_user_id_key\"");
        assertThat(state(error)).isEqualTo("23505");
        assertThat(sql.update(SHOP, other, "another", "Another", "")).isEqualTo(1);
    }

    /** Refused by exactly this rule: without it, the same statement works. */
    private void assertOnly(String table, String constraint, String statement) {
        var error = catchThrowableOfType(DataAccessException.class, () -> owner.update(statement));

        assertThat(error).as(statement).hasMessageContaining("\"" + constraint + "\"");
        assertThat(state(error)).startsWith("23");
        asOwner.executeWithoutResult(transaction -> {
            transaction.setRollbackOnly();
            owner.execute("ALTER TABLE " + table + " DROP CONSTRAINT " + constraint);
            assertThat(owner.update(statement)).as("without the rule").isEqualTo(1);
        });
    }

    /** As the owner of the table, so that no missing right is the reason. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            // The values are SQL with apostrophes of its own.
            quoteCharacter = '"',
            value = {
                "shop_slug_key | 'shop' | 'Other' | ''",
                "shop_slug_form | '' | 'Other' | ''",
                "shop_slug_form | 'Shop' | 'Other' | ''",
                "shop_slug_form | 'tiệm' | 'Other' | ''",
                "shop_slug_form | 'a--b' | 'Other' | ''",
                "shop_slug_form | '-a' | 'Other' | ''",
                "shop_slug_form | 'a-' | 'Other' | ''",
                "shop_slug_form | E'a\\n' | 'Other' | ''",
                "shop_slug_form | repeat('a', 61) | 'Other' | ''",
                "shop_name_length | 'other' | 'ab' | ''",
                "shop_name_length | 'other' | repeat('ế', 61) | ''",
                "shop_description_length | 'other' | 'Other' | repeat('😀', 1001)"
            })
    void brokenNewShops(String constraint, String slug, String name, String description) {
        assertOnly(
                "shop",
                constraint,
                "INSERT INTO shop (owner_user_id, slug, name, description) VALUES ('" + other + "', " + slug + ", "
                        + name + ", " + description + ")");
    }

    @Test
    void longestValuesAreAccepted() {
        assertThat(owner.update(
                        "INSERT INTO shop (owner_user_id, slug, name, description) VALUES (?, repeat('a', 60), repeat('😀', 60), repeat('ế', 1000))",
                        other))
                .isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            // The values are SQL with apostrophes of its own.
            quoteCharacter = '"',
            value = {
                "shop_status_known | status = 'DELETED', decision_reason = 'Ten characters'",
                "shop_decision_reason_length | status = 'REJECTED', decision_reason = '9 letters'",
                "shop_decision_reason_length | status = 'REJECTED', decision_reason = repeat('ế', 501)",
                "shop_decision_reason_fits | status = 'REJECTED'",
                "shop_decision_reason_fits | status = 'SUSPENDED'",
                "shop_decision_reason_fits | decision_reason = 'Ten characters'",
                "shop_proposed_name_length | proposed_name = 'ab', name_review = 'PENDING'",
                "shop_proposed_name_length | proposed_name = repeat('a', 61), name_review = 'PENDING'",
                "shop_name_review_known | proposed_name = 'Other', name_review = 'APPROVED'",
                "shop_name_review_complete | proposed_name = 'Other'",
                "shop_name_review_complete | name_review = 'PENDING'",
                "shop_name_review_reason_length | proposed_name = 'Other', name_review = 'REJECTED', name_review_reason = '9 letters'",
                "shop_name_review_reason_fits | proposed_name = 'Other', name_review = 'REJECTED'",
                "shop_name_review_reason_fits | proposed_name = 'Other', name_review = 'PENDING', name_review_reason = 'Ten characters'",
                "shop_name_review_reason_fits | name_review_reason = 'Ten characters'",
                "shop_review_revision_positive | review_revision = 0",
                "shop_version_not_negative | version = -1"
            })
    void brokenChangesOfAShop(String constraint, String values) {
        assertOnly("shop", constraint, "UPDATE shop SET " + values);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            // The values are SQL with apostrophes of its own.
            quoteCharacter = '"',
            value = {
                "shop_history_review_revision_positive | 'APPLIED', NULL, 'PENDING', 0, 'Shop', NULL",
                "shop_history_name_length | 'APPLIED', NULL, 'PENDING', 1, 'ab', NULL",
                "shop_history_name_fits | 'APPLIED', NULL, 'PENDING', 1, NULL, NULL",
                "shop_history_name_fits | 'NAME_PROPOSED', 'ACTIVE', 'ACTIVE', 1, NULL, NULL",
                "shop_history_reason_length | 'REJECTED', 'PENDING', 'REJECTED', 1, NULL, '9 letters'",
                "shop_history_reason_fits | 'REJECTED', 'PENDING', 'REJECTED', 1, NULL, NULL",
                "shop_history_reason_fits | 'APPROVED', 'PENDING', 'ACTIVE', 1, NULL, 'Ten characters'",
                "shop_history_transition | 'APPLIED', 'ACTIVE', 'PENDING', 1, 'Shop', NULL",
                "shop_history_transition | 'APPLIED', NULL, 'ACTIVE', 1, 'Shop', NULL",
                "shop_history_transition | 'APPROVED', NULL, 'ACTIVE', 1, NULL, NULL",
                "shop_history_transition | 'APPROVED', 'REJECTED', 'ACTIVE', 1, NULL, NULL",
                "shop_history_transition | 'SUSPENDED', 'PENDING', 'SUSPENDED', 1, NULL, 'Ten characters'",
                "shop_history_transition | 'DESCRIPTION_CHANGED', 'PENDING', 'PENDING', 1, NULL, NULL",
                "shop_history_action_known | 'OTHER', 'ACTIVE', 'ACTIVE', 1, NULL, NULL"
            })
    void brokenHistory(String constraint, String values) {
        assertOnly(
                "shop_history",
                constraint,
                "INSERT INTO shop_history (shop_id, actor_id, action, from_status, to_status, review_revision, name, reason)"
                        + " VALUES ('" + shop + "', '" + account + "', " + values + ")");
    }

    /** Every action of M3-03 and M3-04 fits. Nothing in the application writes them yet. */
    @Test
    void historyKnowsEveryTransition() {
        for (var values : new String[] {
            "'APPLIED', 'REJECTED', 'PENDING', 2, 'Shop', NULL",
            "'APPROVED', 'PENDING', 'ACTIVE', 1, NULL, NULL",
            "'REJECTED', 'PENDING', 'REJECTED', 1, NULL, 'Ten characters'",
            "'SUSPENDED', 'ACTIVE', 'SUSPENDED', 1, NULL, 'Ten characters'",
            "'REINSTATED', 'SUSPENDED', 'ACTIVE', 1, NULL, 'Ten characters'",
            "'NAME_PROPOSED', 'ACTIVE', 'ACTIVE', 2, 'Other', NULL",
            "'NAME_WITHDRAWN', 'ACTIVE', 'ACTIVE', 2, NULL, NULL",
            "'NAME_APPROVED', 'ACTIVE', 'ACTIVE', 2, 'Other', NULL",
            "'NAME_REJECTED', 'ACTIVE', 'ACTIVE', 2, 'Other', repeat('ế', 500)",
            "'DESCRIPTION_CHANGED', 'ACTIVE', 'ACTIVE', 1, NULL, NULL"
        }) {
            assertThat(sql.update(
                            "INSERT INTO shop_history (shop_id, actor_id, action, from_status, to_status, review_revision, name,"
                                    + " reason) VALUES (?, ?, " + values + ")",
                            shop,
                            account))
                    .as(values)
                    .isEqualTo(1);
        }
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            // The values are SQL with apostrophes of its own.
            quoteCharacter = '"',
            value = {
                "23503 | INSERT INTO shop (owner_user_id, slug, name, description) VALUES (uuidv7(), 'other', 'Other', '')",
                "23502 | INSERT INTO shop (owner_user_id, slug, name, description) VALUES (NULL, 'other', 'Other', '')",
                "23502 | UPDATE shop SET slug = NULL",
                "23502 | UPDATE shop SET name = NULL",
                "23502 | UPDATE shop SET description = NULL",
                "23502 | UPDATE shop SET status = NULL",
                "23502 | UPDATE shop SET review_revision = NULL",
                "23502 | UPDATE shop SET version = NULL",
                "23502 | UPDATE shop SET created_at = NULL",
                "23502 | UPDATE shop SET updated_at = NULL",
                "23503 | UPDATE shop_history SET shop_id = uuidv7()",
                "23503 | UPDATE shop_history SET actor_id = uuidv7()",
                "23502 | UPDATE shop_history SET actor_id = NULL",
                "23502 | UPDATE shop_history SET created_at = NULL",
                // Neither an account with a shop nor a shop with a history can disappear.
                "23503 | DELETE FROM user_account",
                "23503 | DELETE FROM shop"
            })
    void referencesAndRequiredValues(String state, String statement) {
        owner.update("DELETE FROM user_role");

        assertThat(state(catchThrowableOfType(DataAccessException.class, () -> owner.update(statement))))
                .as(statement)
                .isEqualTo(state);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "UPDATE shop SET id = uuidv7()",
                "UPDATE shop SET owner_user_id = uuidv7()",
                "UPDATE shop SET slug = 'other'",
                "UPDATE shop SET created_at = now()",
                // One forbidden column is enough, whatever the way.
                "UPDATE shop SET name = 'Other', owner_user_id = uuidv7()",
                "INSERT INTO shop (owner_user_id, slug, name, description) VALUES (uuidv7(), 'shop', 'Shop', '')"
                        + " ON CONFLICT (slug) DO UPDATE SET owner_user_id = excluded.owner_user_id",
                "INSERT INTO shop (owner_user_id, slug, name, description, status) VALUES (uuidv7(), 'a', 'Shop', '', 'ACTIVE')",
                "INSERT INTO shop (owner_user_id, slug, name, description, review_revision) VALUES (uuidv7(), 'a', 'Shop', '', 5)",
                "INSERT INTO shop (id, owner_user_id, slug, name, description) VALUES (uuidv7(), uuidv7(), 'a', 'Shop', '')",
                "INSERT INTO shop (owner_user_id, slug, name, description, created_at) VALUES (uuidv7(), 'a', 'Shop', '', now())",
                "DELETE FROM shop",
                "TRUNCATE shop CASCADE",
                "ALTER TABLE shop DROP CONSTRAINT shop_owner_user_id_key",
                "ALTER TABLE shop OWNER TO cun_app",
                "DROP TABLE shop CASCADE",
                "UPDATE shop_history SET reason = 'Ten characters'",
                "UPDATE shop_history SET actor_id = NULL",
                "DELETE FROM shop_history",
                "TRUNCATE shop_history",
                "INSERT INTO shop_history (shop_id, action, to_status, review_revision, name, actor_id, created_at)"
                        + " VALUES (uuidv7(), 'APPLIED', 'PENDING', 1, 'Shop', uuidv7(), now())",
                "INSERT INTO shop_history (id, shop_id, action, to_status, review_revision, name, actor_id)"
                        + " VALUES (uuidv7(), uuidv7(), 'APPLIED', 'PENDING', 1, 'Shop', uuidv7())",
                "ALTER TABLE shop_history DISABLE TRIGGER ALL",
                "DROP TABLE shop_history"
            })
    void applicationMayNotRun(String statement) {
        var before = everything();

        // As cun_app, the role of the running application.
        assertThat(sql.queryForObject("SELECT current_user::text", String.class))
                .isEqualTo("cun_app");
        var error = catchThrowableOfType(DataAccessException.class, () -> sql.execute(statement));

        assertThat(error).as(statement).isNotNull();
        assertThat(state(error)).as(statement).isEqualTo("42501");
        assertThat(everything()).isEqualTo(before);
    }

    /** PostgreSQL refuses a grant of a right that the role does not have only with a warning, so the rights are compared. */
    @Test
    void applicationCannotPassRightsOn() {
        sql.execute("GRANT SELECT ON shop TO PUBLIC");

        assertThat(sql.queryForObject(
                        "SELECT count(*) FROM pg_class, aclexplode(relacl) AS r WHERE relname IN ('shop', 'shop_history') AND r.grantee = 0",
                        Integer.class))
                .isZero();
    }

    @Test
    void designedIndexesExist() {
        assertThat(sql.queryForList(
                        "SELECT regexp_replace(indexdef, '^.* (ON .*)$', '\\1') FROM pg_indexes"
                                + " WHERE tablename IN ('shop', 'shop_history') ORDER BY indexname",
                        String.class))
                .containsExactlyInAnyOrder(
                        "ON cun.shop_history USING btree (id)",
                        "ON cun.shop_history USING btree (shop_id, created_at)",
                        "ON cun.shop USING btree (created_at) WHERE (name_review = 'PENDING'::text)",
                        "ON cun.shop USING btree (owner_user_id)",
                        "ON cun.shop USING btree (id)",
                        "ON cun.shop USING btree (slug)",
                        "ON cun.shop USING btree (status, created_at)");
    }

    /** Old names still work, other ones do not. */
    @ParameterizedTest
    @CsvSource({
        "PASSWORD_CHANGED, ACCOUNT, true",
        "ROLE_GRANTED, ACCOUNT, true",
        "SHOP_APPROVED, SHOP, true",
        "SHOP_REJECTED, SHOP, true",
        "SHOP_SUSPENDED, SHOP, true",
        "SHOP_REINSTATED, SHOP, true",
        "SHOP_NAME_APPROVED, SHOP, true",
        "SHOP_NAME_REJECTED, SHOP, true",
        "SHOP_APPLIED, SHOP, false",
        "SHOP_APPROVED, PRODUCT, false"
    })
    void auditLogKnowsTheDecisions(String action, String target, boolean known) {
        var insert = "INSERT INTO audit_log (actor_type, action, target_type, target_id, details) VALUES ('COMMAND', '"
                + action + "', '" + target + "', uuidv7(), '{}')";

        var error = catchThrowableOfType(DataAccessException.class, () -> sql.update(insert));

        assertThat(error == null ? "stored" : state(error)).isEqualTo(known ? "stored" : "23514");
    }
}
