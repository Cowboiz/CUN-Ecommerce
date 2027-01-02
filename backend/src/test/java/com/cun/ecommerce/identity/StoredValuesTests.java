package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.Browser;
import com.cun.fixture.Canaries;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Which value is in which column after a person has used every flow (ID-18). The comparison is exact in both directions: a value
 * in one more place is a leak, and one that is missing would mean that the search does not work.
 */
@Tag("database")
class StoredValuesTests extends PasswordResetTestBase {

    private final String canary = UUID.randomUUID().toString().replace("-", "");
    private final Canaries values = new Canaries();

    @AfterEach
    void removeEntries() {
        owner.execute("TRUNCATE audit_log");
    }

    @Test
    void everyValueIsOnlyWhereItBelongs() throws Exception {
        var email = values.add("email", "mail" + canary + "@example.test");
        var password = values.add("password", "pass" + canary);
        useEveryFlow(email, password);

        assertThat(places(owner))
                .containsExactly(
                        "address.phone: phone",
                        "address.province: province",
                        "address.recipient: recipient",
                        "address.street: street",
                        "address.ward: ward",
                        "password_reset_token.token_hash: hash of the open link",
                        "password_reset_token.token_hash: hash of the used link",
                        "shop.decision_reason: reason of an admin",
                        "shop.description: description of the shop",
                        "shop.name: name of the shop",
                        "shop_history.name: name of the shop",
                        "shop_history.reason: reason of an admin",
                        // Ended sessions are gone: the first with the change of the password, the second when it was
                        // used again
                        // after the reset. The token of a guest exists only in the browser.
                        "spring_session.session_id: session",
                        "spring_session_attributes.attribute_bytes: CSRF token",
                        "user_account.display_name: new name",
                        "user_account.email: email",
                        // The hashes of the first two passwords are gone. Each was here before the next change.
                        "user_account.password_hash: hash of the third password");
        assertThat(openLinks()).isEqualTo(1);
        // Both changes left an entry, the name, the address and the application for a shop none.
        assertThat(sql.queryForList("SELECT action FROM audit_log ORDER BY id", String.class))
                .containsExactly("PASSWORD_CHANGED", "PASSWORD_RESET");
        assertThat(sql.queryForObject("SELECT count(*) FROM auth_throttle", Integer.class))
                .isPositive();
    }

    /** The search also finds a value inside a longer text and inside bytes. */
    @Test
    void searchFindsAPlantedValue() {
        var password = values.add("password", "pass" + canary);
        var asOwner = new TransactionTemplate(new JdbcTransactionManager(owner.getDataSource()));
        asOwner.executeWithoutResult(status -> {
            status.setRollbackOnly();
            owner.execute("CREATE TABLE planted (note text, content bytea, details jsonb)");
            owner.update(
                    "INSERT INTO planted VALUES (?, convert_to(?, 'UTF8'), jsonb_build_object('a', ?::text))",
                    "x" + password.toUpperCase() + "x",
                    "x" + password + "x",
                    password);

            assertThat(places(owner))
                    .containsExactly(
                            "planted.content: password", "planted.details: password", "planted.note: password");
        });
    }

    /** The same with the two kinds of hashes, which are copied here to places where they do not belong. */
    @Test
    void searchFindsACopiedHash() throws Exception {
        values.add("password hash", bcrypt(HASH));
        values.add("link hash", sha256(newToken(account)));
        var asOwner = new TransactionTemplate(new JdbcTransactionManager(owner.getDataSource()));
        asOwner.executeWithoutResult(status -> {
            status.setRollbackOnly();
            owner.execute("""
                    CREATE TABLE planted AS
                    SELECT password_hash AS note, convert_to(password_hash, 'UTF8') AS content, token_hash AS copy,
                           jsonb_build_object('a', encode(token_hash, 'hex')) AS details
                      FROM user_account JOIN password_reset_token ON user_id = user_account.id""");

            assertThat(places(owner))
                    .containsExactly(
                            "password_reset_token.token_hash: link hash",
                            "planted.content: password hash",
                            "planted.copy: link hash",
                            "planted.details: link hash",
                            "planted.note: password hash",
                            "user_account.password_hash: password hash");
        });
    }

    private void useEveryFlow(String email, String password) throws Exception {
        var requestId = values.add("request ID", "request-" + UUID.randomUUID());
        values.add("address of the client", "127.0.0.1");
        browser = new Browser(port);
        browser.me();
        values.add("CSRF token of a guest", browser.token());
        var name = values.add("first name", "First " + canary);
        var registration = Map.of("email", email, "password", password, "displayName", name);
        assertThat(send(browser, HttpMethod.POST, "/api/v1/auth/register", registration)
                        .status())
                .isEqualTo(201);
        rememberHash("first", email);
        assertThat(browser.login(email, "x" + password, "X-Request-ID", requestId)
                        .status())
                .isEqualTo(401);
        assertThat(browser.login(email, password).status()).isEqualTo(200);
        browser.me();
        values.add("first session", browser.session());
        values.add("first CSRF token", browser.token());

        var newName = Map.of("displayName", values.add("new name", "Second " + canary));
        assertThat(send(browser, HttpMethod.PATCH, "/api/v1/me", newName).status())
                .isEqualTo(200);
        var address = AddressTests.address(values.add("recipient", "Recipient " + canary));
        address.put("phone", values.add("phone", "09" + (10_000_000 + new SecureRandom().nextInt(90_000_000))));
        address.put("province", values.add("province", "Province " + canary));
        address.put("ward", values.add("ward", "Ward " + canary));
        address.put("street", values.add("street", "Street " + canary));
        assertThat(send(browser, HttpMethod.POST, "/api/v1/me/addresses", address)
                        .status())
                .isEqualTo(201);

        var shop = Map.of(
                "name", values.add("name of the shop", "Shop " + canary),
                "description", values.add("description of the shop", "About " + canary));
        assertThat(send(browser, HttpMethod.POST, "/api/v1/shop-applications", shop)
                        .status())
                .isEqualTo(201);
        // Stands for an admin until M3-03.
        var reason = values.add("reason of an admin", "Because " + canary);
        sql.update("UPDATE shop SET status = 'REJECTED', decision_reason = ?", reason);
        sql.update("""
                INSERT INTO shop_history (shop_id, action, from_status, to_status, review_revision, reason, actor_id)
                SELECT id, 'REJECTED', 'PENDING', 'REJECTED', 1, ?, owner_user_id FROM shop""", reason);

        var second = values.add("second password", "second" + canary);
        var change = Map.of("currentPassword", password, "newPassword", second);
        assertThat(send(browser, HttpMethod.PUT, "/api/v1/me/password", change).status())
                .isEqualTo(204);
        rememberHash("second", email);
        values.add("second session", browser.session());

        var third = values.add("third password", "third" + canary);
        var used = Map.of("token", link("used link", email, 1), "newPassword", third);
        assertThat(send(new Browser(port), HttpMethod.POST, "/api/v1/auth/password-resets", used)
                        .status())
                .isEqualTo(204);
        rememberHash("third", email);
        assertThat(browser.me().status()).as("session from before the reset").isEqualTo(401);
        link("open link", email, 2);
        browser = new Browser(port);
        assertThat(browser.login(email, third).status()).isEqualTo(200);
        browser.me();
        values.add("session", browser.session());
        values.add("CSRF token", browser.token());
    }

    private String link(String kind, String email, int numberOfEmails) throws Exception {
        assertThat(send(
                                new Browser(port),
                                HttpMethod.POST,
                                "/api/v1/auth/password-reset-requests",
                                Map.of("email", email))
                        .status())
                .isEqualTo(202);
        var token = values.add(kind, MAIL.await(numberOfEmails).text().replaceAll("(?s).*#token=(\\S+).*", "$1"));
        // Calculated from the link in the email, not read from the database.
        values.add("hash of the " + kind, sha256(token));
        assertThat(places(owner)).contains("password_reset_token.token_hash: hash of the " + kind);
        return token;
    }

    /** Also shows that the search finds it while it is in use. */
    private void rememberHash(String number, String email) {
        var kind = "hash of the " + number + " password";
        values.add(
                kind,
                bcrypt(sql.queryForObject(
                        "SELECT password_hash FROM user_account WHERE email = ?", String.class, email)));
        assertThat(places(owner))
                .filteredOn(place -> place.contains("password_hash") || place.contains(" password"))
                .containsExactly("user_account.password_hash: " + kind);
    }

    /** Without the name of the algorithm in front, so that a copy without it is found too. */
    private static String bcrypt(String stored) {
        assertThat(stored.startsWith("{bcrypt}$2a$")).as("form of the hash").isTrue();
        return stored.substring("{bcrypt}".length());
    }

    /** In the form in which the search sees bytes. */
    private static String sha256(String token) throws Exception {
        return HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
    }

    /** In every column of every table, so a new table is searched without a change here. */
    private List<String> places(JdbcTemplate connection) {
        var places = new TreeSet<String>();
        for (var table : connection.queryForList("""
                SELECT relname FROM pg_class
                 WHERE relnamespace = 'cun'::regnamespace AND relkind IN ('r', 'p', 'v', 'm')""", String.class)) {
            // The quoted form of JSON is not used: ->> gives the text, and bytes as \\x with hexadecimal digits.
            var cells = connection.queryForList("SELECT c.key AS name, c.value AS content FROM " + table
                    + " t, jsonb_each_text(to_jsonb(t)) c WHERE c.value IS NOT NULL");
            for (var cell : cells) {
                values.in((String) cell.get("content"))
                        .forEach(kind -> places.add(table + "." + cell.get("name") + ": " + kind));
            }
        }
        return List.copyOf(places);
    }
}
