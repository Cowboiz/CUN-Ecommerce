package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.cun.ecommerce.config.RoleEndpoints;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** Who may call what (ID-09), and what happens when a role changes while somebody is logged in (ID-23). */
@Tag("database")
@ActiveProfiles("role-endpoints")
class RoleTests extends LoginTestBase {

    private static final String PATH = RoleEndpoints.PATH;
    private static final List<String> LIMITED = List.of("/login", "/customer", "/seller", "/admin", "/shops/mine");

    @Autowired
    RoleEndpoints.Endpoints endpoints;

    private Browser user;

    @BeforeEach
    void freshBrowser() {
        // The endpoints of this test are not in the contract.
        user = new Browser(port, false);
        endpoints.calls().set(0);
    }

    @AfterEach
    void removeEntries() {
        owner.execute("TRUNCATE audit_log");
    }

    /** The roles are independent: an ADMIN alone is neither CUSTOMER nor SELLER. */
    @ParameterizedTest
    @CsvSource({
        "'',                     /login",
        "CUSTOMER,               /login /customer",
        "SELLER,                 /login /seller /shops/mine",
        "ADMIN,                  /login /admin",
        "CUSTOMER SELLER,        /login /customer /seller /shops/mine",
        "SELLER ADMIN,           /login /seller /admin /shops/mine",
        "CUSTOMER SELLER ADMIN,  /login /customer /seller /admin /shops/mine"
    })
    void eachRoleOpensOnlyItsOwnEndpoints(String roles, String allowed) {
        setRoles(roles.split(" "));
        logIn();
        var open = Set.of(allowed.split(" "));

        for (var path : LIMITED) {
            var answer = get(path);
            if (open.contains(path)) {
                assertThat(answer.status()).as(path).isEqualTo(200);
            } else {
                assertRefused(answer, 403, "ACCESS_DENIED");
            }
        }
        assertThat(get("/public").status()).isEqualTo(200);
        assertThat(endpoints.calls()).hasValue(open.size() + 1);
    }

    @Test
    void guestGetsOnlyWhatIsPublic() {
        for (var path : LIMITED) {
            assertRefused(get(path), 401, "UNAUTHENTICATED");
        }
        assertThat(endpoints.calls()).hasValue(0);
        assertThat(get("/public").status()).isEqualTo(200);
        assertThat(get("/shops/1").status()).isEqualTo(200);
    }

    /** The controller exists. Only the rule is missing, as after a mistake. */
    @Test
    void endpointWithoutARuleIsClosedForEverybody() {
        assertRefused(get("/forgotten"), 401, "UNAUTHENTICATED");

        setRoles("CUSTOMER", "SELLER", "ADMIN");
        logIn();
        assertRefused(get("/forgotten"), 403, "ACCESS_DENIED");
        // The rule is for GET.
        assertRefused(user.send(HttpMethod.POST, PATH + "/admin", null), 403, "ACCESS_DENIED");
        assertThat(endpoints.calls()).hasValue(0);
    }

    /** The endpoints of production, as in API_CONTRACT.md. 400 means that the request came through and had no valid content. */
    @ParameterizedTest
    @ValueSource(strings = {"guest", "CUSTOMER", "SELLER", "ADMIN", "CUSTOMER SELLER ADMIN"})
    void endpointsOfProduction(String who) {
        var guest = who.equals("guest");
        if (!guest) {
            setRoles(who.split(" "));
            logIn();
        }

        assertThat(user.send(HttpMethod.GET, "/api/actuator/health", null).status())
                .isEqualTo(200);
        assertThat(user.me().status()).isEqualTo(guest ? 401 : 200);
        assertThat(user.send(HttpMethod.POST, "/api/v1/auth/register", "{}").status())
                .isEqualTo(400);
        assertThat(user.send(HttpMethod.POST, "/api/v1/auth/login", "{}").status())
                .isEqualTo(400);
        for (var path : List.of(
                "/api/actuator/health/db", "/api/v1/admin/accounts", "/api/v1/seller/products", "/error", "/")) {
            assertThat(user.send(HttpMethod.GET, path, null).status()).as(path).isEqualTo(guest ? 401 : 403);
        }
        assertThat(user.send(HttpMethod.POST, "/api/v1/auth/logout", null).status())
                .isEqualTo(guest ? 401 : 204);
    }

    /** ID-23: the usual way (V2). All sessions end, and the next login has only the remaining roles. */
    @Test
    void removedRoleEndsTheSession() {
        setRoles("CUSTOMER", "ADMIN");
        logIn();
        assertThat(get("/admin").status()).isEqualTo(200);

        setRoles("CUSTOMER");
        owner.update("UPDATE user_account SET security_version = security_version + 1");

        assertRefused(get("/admin"), 401, "UNAUTHENTICATED");
        assertThat(sessions()).isZero();
        logIn();
        assertRefused(get("/admin"), 403, "ACCESS_DENIED");
        assertThat(get("/customer").status()).isEqualTo(200);
    }

    /** ID-23: somebody forgot to raise the version (V6). The session continues, without the right. */
    @Test
    void removedRoleIsGoneAlsoWithoutANewVersion() {
        setRoles("CUSTOMER", "ADMIN");
        logIn();
        assertThat(get("/admin").status()).isEqualTo(200);

        setRoles("CUSTOMER");

        assertRefused(get("/admin"), 403, "ACCESS_DENIED");
        assertRefused(user.send(HttpMethod.POST, PATH + "/admin/name", "\"new\""), 403, "ACCESS_DENIED");
        assertThat(get("/customer").status()).isEqualTo(200);
        assertThat(endpoints.calls()).hasValue(2);
        assertThat(sql.queryForObject("SELECT display_name FROM user_account", String.class))
                .isEqualTo("An");
    }

    /** E4: somebody else may have the same open session. Any other role counts from the next request on. */
    @Test
    void newSellerRoleWorksOnlyAfterANewLogin() {
        logIn();

        setRoles("CUSTOMER", "SELLER", "ADMIN");

        assertRefused(get("/seller"), 403, "ACCESS_DENIED");
        assertThat(get("/admin").status()).isEqualTo(200);
        logIn();
        assertThat(get("/seller").status()).isEqualTo(200);
    }

    /** The request has passed the rule. Then the right goes away, before the transaction of the action asks for it again. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "UPDATE user_account SET security_version = security_version + 1 | 401 | UNAUTHENTICATED",
                "UPDATE user_account SET status = 'LOCKED' | 401 | UNAUTHENTICATED",
                "DELETE FROM user_role WHERE role = 'SELLER' | 403 | ACCESS_DENIED"
            })
    void rightIsCheckedAgainInsideTheTransaction(String change, int status, String code) {
        setRoles("CUSTOMER", "SELLER");
        logIn();
        assertThat(user.send(HttpMethod.POST, PATH + "/seller/work", null).status())
                .isEqualTo(200);
        assertThat(entries()).hasSize(1);
        var session = user.session();
        doAnswer(call -> {
                    var result = call.callRealMethod();
                    owner.update(change);
                    return result;
                })
                .doCallRealMethod()
                .when(logins)
                .accountOfSession(any());

        assertRefused(user.send(HttpMethod.POST, PATH + "/seller/work", null), status, code);

        assertThat(entries()).hasSize(1);
        assertThat(user.session().equals(session)).as("cookie is left alone").isTrue();
    }

    @Test
    void lockedAdminIsNobody() {
        setRoles("ADMIN");
        logIn();
        setStatus("LOCKED");

        assertRefused(get("/admin"), 401, "UNAUTHENTICATED");
        assertThat(endpoints.calls()).hasValue(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"user_role", "user_account", "spring_session"})
    void databaseErrorGivesNoRight(String table) {
        setRoles("ADMIN");
        logIn();
        owner.execute("ALTER TABLE " + table + " RENAME TO gone");
        try {
            assertRefused(get("/admin"), 500, "INTERNAL_ERROR");
            assertRefused(get("/login"), 500, "INTERNAL_ERROR");
        } finally {
            owner.execute("ALTER TABLE gone RENAME TO " + table);
        }
        assertThat(endpoints.calls()).hasValue(0);
        assertThat(get("/admin").status()).isEqualTo(200);
    }

    /** Everything a client could try to be more than it is. */
    @Test
    void rolesFromTheClientAreIgnored() {
        logIn();
        user.cookies.put("role", "ADMIN");
        user.cookies.put("roles", "ROLE_ADMIN");
        var headers = new String[] {
            "X-Role", "ADMIN", "X-Roles", "ROLE_ADMIN", "X-Authorities", "ROLE_ADMIN", "X-User-Id", account.toString()
        };

        assertRefused(
                user.send(
                        HttpMethod.GET,
                        PATH + "/admin?role=ADMIN&roles=ROLE_ADMIN&authority=ROLE_ADMIN",
                        null,
                        headers),
                403,
                "ACCESS_DENIED");
        assertRefused(
                user.send(HttpMethod.POST, PATH + "/admin/name", "{\"roles\":[\"ADMIN\"]}", headers),
                403,
                "ACCESS_DENIED");
        user.login(EMAIL, PASSWORD, headers);
        assertThat(user.me(headers).json()).containsEntry("roles", List.of("CUSTOMER"));
        assertThat(endpoints.calls()).hasValue(0);
    }

    /** Also nothing in the stored session is asked. */
    @Test
    void sessionKnowsNoRole() {
        setRoles("CUSTOMER", "SELLER", "ADMIN");
        logIn();

        assertThat(sql.queryForList(
                        "SELECT attribute_name FROM spring_session_attributes ORDER BY attribute_name", String.class))
                .containsExactly("accountId", "csrfToken", "loginTime", "securityVersion", "sellerGrant");
    }

    /** Spring MVC takes the special path although the general one is public. The rules must choose the same. */
    @Test
    void ruleOfTheMoreSpecialPathCounts() {
        assertThat(get("/shops/other").status()).isEqualTo(200);
        assertRefused(get("/shops/mine"), 401, "UNAUTHENTICATED");
    }

    /** The complete way: role, CSRF token, action, entry with the account of the login and the correlation ID of the server. */
    @Test
    void auditedActionNamesAccountAndRequest() {
        setRoles("ADMIN");
        logIn();
        var token = user.cookies.remove("XSRF-TOKEN");
        assertRefused(user.send(HttpMethod.POST, PATH + "/admin/name", "\"new\""), 403, "CSRF_TOKEN_INVALID");
        assertThat(entries()).isEmpty();

        user.cookies.put("XSRF-TOKEN", token);
        // The client chooses the request ID, here a UUID that would fit into the column, and uses it twice.
        var chosen = UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            var answer = user.send(
                    HttpMethod.POST,
                    PATH + "/admin/name",
                    "\"new\"",
                    "X-Request-ID",
                    chosen.toString(),
                    "X-Correlation-ID",
                    chosen.toString());
            assertThat(answer.status()).isEqualTo(200);
            assertThat(answer.requestId()).isEqualTo(chosen.toString());
        }

        assertThat(entries())
                .hasSize(2)
                .allSatisfy(entry ->
                        assertThat(entry).containsEntry("actor_type", "ACCOUNT").containsEntry("actor_id", account));
        assertThat(entries())
                .extracting(entry -> entry.get("correlation_id"))
                .doesNotContainNull()
                .doesNotContain(chosen)
                .doesNotHaveDuplicates();
    }

    /** As the frontend: the login ends the CSRF token of the guest, and /auth/me brings the one of the session. */
    private void logIn() {
        user.login(EMAIL, PASSWORD);
        user.me();
    }

    private Answer get(String path) {
        return user.send(HttpMethod.GET, PATH + path, null);
    }

    private List<Map<String, Object>> entries() {
        return sql.queryForList("SELECT * FROM audit_log");
    }

    private void setRoles(String... roles) {
        owner.update("DELETE FROM user_role WHERE user_id = ?", account);
        var rows = new ArrayList<Object[]>();
        for (var role : roles) {
            if (!role.isEmpty()) {
                rows.add(new Object[] {account, role});
            }
        }
        owner.batchUpdate("INSERT INTO user_role (user_id, role) VALUES (?, ?)", rows);
    }
}
