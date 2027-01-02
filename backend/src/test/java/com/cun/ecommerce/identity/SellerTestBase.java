package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.serializer.support.DeserializingConverter;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;

/** Somebody becomes a seller. Shops do not exist yet, so this stands for the approval: an admin, both locks, the grant. */
abstract class SellerTestBase extends PasswordResetTestBase {

    static final String ADMIN_EMAIL = "admin@example.test";

    @Autowired
    IdentityApi identity;

    CurrentUser admin;

    @BeforeEach
    void oneAdmin() {
        admin = admin(ADMIN_EMAIL);
    }

    CurrentUser admin(String email) {
        var id = account(email, HASH);
        sql.update("INSERT INTO user_role (user_id, role) VALUES (?, 'ADMIN')", id);
        return new CurrentUser(id, 0, null);
    }

    /** Inside a transaction. */
    void grant() {
        assertThat(identity.lockForGrant(admin, account)).isTrue();
        identity.grantSeller(account);
    }

    void approve() {
        transaction.executeWithoutResult(status -> grant());
    }

    /** Nothing in the application removes a role yet (M7), and it has no right to. Without a new version, on purpose. */
    void removeSeller() {
        assertThat(owner.update("DELETE FROM user_role WHERE user_id = ? AND role = 'SELLER'", account))
                .isEqualTo(1);
    }

    UUID storedGrant() {
        return sql.queryForObject(
                "SELECT grant_id FROM user_role WHERE user_id = ? AND role = 'SELLER'", UUID.class, account);
    }

    /** The value in the session of this browser, or null. */
    static Object grantIn(Browser browser, JdbcTemplate sql) {
        return sql
                .queryForList(
                        "SELECT attribute_bytes FROM spring_session_attributes JOIN spring_session ON primary_id = session_primary_id"
                                + " WHERE session_id = ? AND attribute_name = 'sellerGrant'",
                        byte[].class,
                        browser.session())
                .stream()
                .map(bytes -> new DeserializingConverter().convert(bytes))
                .findFirst()
                .orElse(null);
    }

    void assertCustomer(Browser browser) {
        assertRoles(browser.me(), "CUSTOMER");
    }

    void assertSeller(Browser browser) {
        assertRoles(browser.me(), "CUSTOMER", "SELLER");
        assertThat(storedGrant().toString().equals(grantIn(browser, sql)))
                .as("the session has the present grant")
                .isTrue();
    }

    static void assertRoles(Answer answer, String... roles) {
        assertLoggedIn(answer);
        assertThat(answer.json()).containsEntry("roles", List.of(roles));
    }

    static Answer changePassword(Browser browser, String current, String next) {
        return send(
                browser,
                HttpMethod.PUT,
                "/api/v1/me/password",
                Map.of("currentPassword", current, "newPassword", next));
    }

    /** With the exception of the action itself, if it has one. */
    static <T> T result(CompletableFuture<T> running) throws Exception {
        try {
            return running.get(20, TimeUnit.SECONDS);
        } catch (ExecutionException error) {
            throw error.getCause() instanceof Exception cause ? cause : error;
        }
    }
}
