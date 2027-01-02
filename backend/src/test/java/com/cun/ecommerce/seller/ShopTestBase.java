package com.cun.ecommerce.seller;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.identity.PasswordResetTestBase;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** One customer, logged in, without a shop. */
public abstract class ShopTestBase extends PasswordResetTestBase {

    protected static final String APPLICATIONS = "/api/v1/shop-applications";
    protected static final String OWN = "/api/v1/seller/shop";
    protected static final String REASON = "The name belongs to somebody else.";

    protected TransactionTemplate asOwner;

    @BeforeEach
    void logIn() {
        asOwner = new TransactionTemplate(new JdbcTransactionManager(owner.getDataSource()));
        assertLoggedIn(browser.login(EMAIL, PASSWORD));
        browser.me();
    }

    protected static Map<String, Object> shop(String name) {
        return Map.of("name", name, "description", "About " + name);
    }

    protected static Answer apply(Browser browser, String name) {
        return send(browser, HttpMethod.POST, APPLICATIONS, shop(name));
    }

    protected static Answer own(Browser browser) {
        return browser.send(HttpMethod.GET, OWN, null);
    }

    /** The same session in another object, because a browser of the tests is not made for several threads. */
    protected Browser copy(Browser original) {
        var copy = new Browser(port);
        copy.cookies.putAll(original.cookies);
        return copy;
    }

    protected Browser login(String email) {
        var other = new Browser(port);
        assertLoggedIn(other.login(email, PASSWORD));
        other.me();
        return other;
    }

    /** Stands for the decisions of an admin until M3-03. It proves nothing about them. */
    protected void decide(UUID shopOwner, String status) {
        var reason = status.equals("REJECTED") || status.equals("SUSPENDED") ? REASON : null;
        assertThat(sql.update(
                        "UPDATE shop SET status = ?, decision_reason = ?, version = version + 1 WHERE owner_user_id = ?",
                        status,
                        reason,
                        shopOwner))
                .isEqualTo(1);
        if (status.equals("REJECTED")) {
            sql.update("""
                    INSERT INTO shop_history (shop_id, action, from_status, to_status, review_revision, reason, actor_id)
                    SELECT id, 'REJECTED', 'PENDING', 'REJECTED', review_revision, ?, owner_user_id
                      FROM shop WHERE owner_user_id = ?""", reason, shopOwner);
        }
    }

    /** Everything that is stored about shops, roles and sessions, to show that nothing has changed. */
    protected List<Object> everything() {
        return List.of(shops(), history(), roles(), sessionContent());
    }

    protected List<String> shops() {
        return sql.queryForList("SELECT s::text FROM shop s ORDER BY id", String.class);
    }

    protected List<String> history() {
        return sql.queryForList("SELECT h::text FROM shop_history h ORDER BY id", String.class);
    }

    /** Action, states, revision and name, and whether the owner did it. */
    protected List<String> events() {
        return sql.queryForList("""
                SELECT concat_ws(' ', action, coalesce(from_status, '-'), to_status, h.review_revision, h.name, actor_id = owner_user_id)
                  FROM shop_history h JOIN shop s ON s.id = shop_id ORDER BY h.id""", String.class);
    }

    protected List<String> roles() {
        return sql.queryForList(
                "SELECT concat_ws(' ', user_id, role, grant_id, security_version) FROM user_role"
                        + " JOIN user_account a ON a.id = user_id ORDER BY 1",
                String.class);
    }

    /** Without the time of the last request. */
    protected List<String> sessionContent() {
        return sql.queryForList("""
                SELECT concat_ws(' ', session_id, creation_time, max_inactive_interval, attribute_name, md5(attribute_bytes))
                  FROM spring_session JOIN spring_session_attributes ON primary_id = session_primary_id ORDER BY 1""", String.class);
    }

    /** Until so many statements wait for another transaction. Needs no connection of the application, which may have none left. */
    protected void awaitLocks(int number) {
        CompletableFuture.runAsync(
                        () -> {
                            try {
                                await(
                                        number + " statements wait",
                                        () -> owner.queryForObject(
                                                        "SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted",
                                                        Integer.class)
                                                == number);
                            } catch (InterruptedException error) {
                                throw new IllegalStateException(error);
                            }
                        },
                        THREADS)
                .orTimeout(30, TimeUnit.SECONDS)
                .join();
    }
}
