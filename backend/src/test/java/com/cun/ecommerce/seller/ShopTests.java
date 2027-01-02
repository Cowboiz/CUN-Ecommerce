package com.cun.ecommerce.seller;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.json.JsonMapper;

/** Applications for a shop and the own shop, over HTTP and with a real PostgreSQL. At the same time: ShopRaceTests. */
@Tag("database")
class ShopTests extends ShopTestBase {

    private static Map<String, Object> expected(String name, String slug, String status, int revision, int version) {
        var shop = new HashMap<>(shop(name));
        shop.putAll(Map.of("slug", slug, "status", status, "reviewRevision", revision, "version", version));
        return shop;
    }

    // One customer

    @Test
    void customerAppliesAndSeesTheShop() {
        assertRefused(own(browser), 404, "NOT_FOUND");
        var before = List.of(roles(), sessionContent());

        var applied = apply(browser, "Tiệm May An");

        assertThat(applied.status()).isEqualTo(201);
        assertThat(applied.headers().getFirst(HttpHeaders.LOCATION)).isEqualTo(OWN);
        var expected = expected("Tiệm May An", "tiem-may-an", "PENDING", 1, 0);
        assertThat(applied.json()).isEqualTo(expected);
        assertThat(own(browser).status()).isEqualTo(200);
        assertThat(own(browser).json()).isEqualTo(expected);
        assertThat(sql.queryForObject("SELECT owner_user_id FROM shop", UUID.class))
                .isEqualTo(account);
        assertThat(events()).containsExactly("APPLIED - PENDING 1 Tiệm May An t");
        // No right to sell, and the same session with the same content.
        assertThat(List.of(roles(), sessionContent())).isEqualTo(before);
        assertThat(cookiesOf(applied)).isEmpty();
        assertThat(browser.me().json()).containsEntry("roles", List.of("CUSTOMER"));
        // An application is no decision.
        assertThat(entries()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "ACTIVE", "SUSPENDED"})
    void onlyARejectedShopCanApplyAgain(String status) {
        apply(browser, "Tiệm May An");
        decide(account, status);
        var before = everything();

        assertRefused(apply(browser, "Other name"), 409, "SHOP_EXISTS");

        assertThat(everything()).isEqualTo(before);
    }

    @Test
    void rejectedShopAppliesAgain() {
        apply(browser, "Tiệm May An");
        decide(account, "REJECTED");
        var id = sql.queryForObject("SELECT id FROM shop", UUID.class);
        var created = sql.queryForObject("SELECT created_at::text FROM shop", String.class);
        var old = history();
        var others = List.of(roles(), sessionContent());

        var again = apply(browser, "Tiệm Khác");

        assertThat(again.status()).isEqualTo(201);
        // The slug of the first application stays. The old reason is only in the history.
        assertThat(again.json()).isEqualTo(expected("Tiệm Khác", "tiem-may-an", "PENDING", 2, 2));
        assertThat(own(browser).json()).isEqualTo(again.json());
        assertThat(sql.queryForObject("SELECT id FROM shop", UUID.class)).isEqualTo(id);
        assertThat(sql.queryForObject("SELECT created_at::text FROM shop", String.class))
                .isEqualTo(created);
        assertThat(history()).hasSize(3).startsWith(old.toArray(String[]::new));
        assertThat(events())
                .containsExactly(
                        "APPLIED - PENDING 1 Tiệm May An t",
                        "REJECTED PENDING REJECTED 1 t",
                        "APPLIED REJECTED PENDING 2 Tiệm Khác t");
        assertThat(List.of(roles(), sessionContent())).isEqualTo(others);
        assertRefused(apply(browser, "Third"), 409, "SHOP_EXISTS");
    }

    @Test
    void ownerSeesEveryStateAndReason() {
        apply(browser, "Tiệm May An");
        for (var status : List.of("PENDING", "ACTIVE", "REJECTED", "SUSPENDED")) {
            decide(account, status);
            var shop = own(browser);

            assertThat(shop.status()).isEqualTo(200);
            assertThat(shop.json()).containsEntry("status", status);
            assertThat(shop.json().get("decisionReason"))
                    .isEqualTo(status.equals("REJECTED") || status.equals("SUSPENDED") ? REASON : null);
        }

        decide(account, "ACTIVE");
        sql.update(
                "UPDATE shop SET proposed_name = 'New name', name_review = 'REJECTED', name_review_reason = ?", REASON);
        assertThat(own(browser).json())
                .containsEntry("name", "Tiệm May An")
                .containsEntry("proposedName", "New name")
                .containsEntry("nameReview", "REJECTED")
                .containsEntry("nameReviewReason", REASON);
        // Nothing else exists, such as the ID of an admin. The contract has no such field either.
        assertThat(own(browser).json())
                .containsOnlyKeys(
                        "name",
                        "slug",
                        "description",
                        "status",
                        "proposedName",
                        "nameReview",
                        "nameReviewReason",
                        "reviewRevision",
                        "version");
    }

    // Who

    @Test
    void guestHasNoShop() {
        var guest = new Browser(port);

        assertRefused(own(guest), 401, "UNAUTHENTICATED");
        assertRefused(apply(guest, "Shop"), 401, "UNAUTHENTICATED");
        assertThat(shops()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "UPDATE spring_session SET expiry_time = 1, last_access_time = 1",
                "UPDATE user_account SET security_version = security_version + 1",
                "UPDATE user_account SET status = 'LOCKED'"
            })
    void endedLoginHasNoShop(String end) {
        for (var request : List.<Supplier<Answer>>of(
                () -> own(copy(browser)), () -> send(copy(browser), HttpMethod.POST, APPLICATIONS, shop("Shop")))) {
            sql.update(end);
            assertRefused(request.get(), 401, "UNAUTHENTICATED");
        }
        assertThat(shops()).isEmpty();
    }

    @Test
    void applicationNeedsTheCsrfTokenOfTheSession() {
        var cookies = "__Host-CUN_SESSION=" + browser.session() + "; XSRF-TOKEN=" + browser.token();
        var body = JsonMapper.shared().writeValueAsString(shop("Shop"));
        for (var headers : List.of(
                new String[] {"Cookie", cookies, "Content-Type", "application/json"},
                new String[] {"Cookie", cookies, "Content-Type", "application/json", "X-XSRF-TOKEN", "wrong"})) {
            assertRefused(
                    new ApiClient(port).send(HttpMethod.POST, APPLICATIONS, body, headers), 403, "CSRF_TOKEN_INVALID");
        }
        assertThat(shops()).isEmpty();
    }

    /** Roles do not include each other, and no role opens the shop of somebody else. */
    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "SELLER", "ADMIN"})
    void nobodyReachesTheShopOfSomebodyElse(String role) {
        apply(browser, "Tiệm May An");
        var before = shops();
        var other = account("other@example.test", HASH);
        owner.update("DELETE FROM user_role WHERE user_id = ?", other);
        sql.update("INSERT INTO user_role (user_id, role) VALUES (?, ?)", other, role);
        var stranger = login("other@example.test");

        assertRefused(own(stranger), 404, "NOT_FOUND");
        // Values that a client invents change nothing.
        // Without the check of the contract, which knows no parameters here.
        var curious = new Browser(port, false);
        curious.cookies.putAll(stranger.cookies);
        var query = curious.send(HttpMethod.GET, OWN + "?ownerId=" + account + "&owner_user_id=" + account, null);
        assertRefused(query, 404, "NOT_FOUND");
        var body = new HashMap<>(shop("Foreign"));
        body.putAll(Map.of("ownerUserId", account, "owner_user_id", account, "accountId", account));
        var applied = send(stranger, HttpMethod.POST, APPLICATIONS, body);

        if (role.equals("CUSTOMER")) {
            assertThat(applied.status()).isEqualTo(201);
            assertThat(own(stranger).json()).containsEntry("name", "Foreign");
            assertThat(sql.queryForObject("SELECT owner_user_id FROM shop WHERE name = 'Foreign'", UUID.class))
                    .isEqualTo(other);
        } else {
            assertRefused(applied, 403, "ACCESS_DENIED");
        }
        assertThat(own(browser).json()).containsEntry("name", "Tiệm May An");
        assertThat(shops()).containsAll(before);
    }

    /** With a method that the contract does not describe, so without its check. */
    @Test
    void nothingElseIsOpen() {
        sql.update("INSERT INTO user_role (user_id, role) VALUES (?, 'ADMIN')", account);
        browser = new Browser(port, false);
        browser.login(EMAIL, PASSWORD);
        browser.me();
        apply(browser, "Shop");

        for (var request : Map.of(
                        HttpMethod.PATCH, OWN,
                        HttpMethod.PUT, OWN,
                        HttpMethod.DELETE, OWN,
                        HttpMethod.GET, APPLICATIONS,
                        HttpMethod.HEAD, OWN + "/x",
                        HttpMethod.POST, "/api/v1/admin/shops/" + UUID.randomUUID() + "/approve")
                .entrySet()) {
            var body = request.getKey() == HttpMethod.GET || request.getKey() == HttpMethod.HEAD ? null : "{}";
            assertThat(browser.send(request.getKey(), request.getValue(), body).status())
                    .as(request.toString())
                    .isEqualTo(403);
        }
        for (var path : List.of("/api/v1/admin/shops", "/api/v1/shops/shop", "/api/v1/seller", OWN + "/history")) {
            assertThat(browser.send(HttpMethod.GET, path, null).status())
                    .as(path)
                    .isEqualTo(403);
        }
    }

    // What

    static Stream<Arguments> texts() {
        var emoji = "\uD83D\uDE00";
        // Three characters before NFC, one afterwards.
        var decomposed = "e\u0302\u0301";
        return Stream.of(
                Arguments.of("ab", "", "name"),
                Arguments.of("abc", "", null),
                Arguments.of("ế".repeat(60), "ế".repeat(1000), null),
                Arguments.of(emoji.repeat(60), emoji.repeat(1000), null),
                Arguments.of(decomposed.repeat(60), decomposed.repeat(1000), null),
                Arguments.of("a".repeat(61), "", "name"),
                Arguments.of(emoji.repeat(61), "", "name"),
                Arguments.of(decomposed.repeat(2), "", "name"),
                Arguments.of("  ab  ", "", "name"),
                Arguments.of("abc", emoji.repeat(1001), "description"),
                Arguments.of("abc", "a".repeat(1001), "description"),
                Arguments.of("abc", "one\ntwo", null),
                Arguments.of("a\nbc", "", "name"),
                Arguments.of("abc", "a\u0000b", "description"));
    }

    /** What the request accepts, the database accepts too. */
    @ParameterizedTest
    @MethodSource
    void texts(String name, String description, String wrong) {
        var before = everything();
        var answer = send(browser, HttpMethod.POST, APPLICATIONS, Map.of("name", name, "description", description));

        if (wrong == null) {
            assertThat(answer.status()).isEqualTo(201);
            return;
        }
        assertRefused(answer, 400, "VALIDATION_FAILED");
        @SuppressWarnings("unchecked")
        var errors = (List<Map<String, String>>) answer.json().get("errors");
        assertThat(errors).singleElement().satisfies(error -> assertThat(error).containsEntry("field", wrong));
        assertThat(everything()).isEqualTo(before);
    }

    @Test
    void textIsStoredInItsNormalForm() {
        var answer = send(
                browser,
                HttpMethod.POST,
                APPLICATIONS,
                Map.of("name", "\u00a0Tie\u0323\u0302m  May ", "description", "\n one\ntwo \n"));

        assertThat(answer.json()).containsEntry("name", "Tiệm  May").containsEntry("description", "one\ntwo");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"description\": \"\"}",
                "{\"name\": \"Shop\"}",
                "{\"name\": null, \"description\": \"\"}",
                "{\"name\": 12345, \"description\": \"\"}",
                "{\"name\": [\"Shop\"], \"description\": \"\"}",
                "{\"name\": \"Shop\", \"description\": {}}",
                "{\"name\": \"Sh\\ud800op\", \"description\": \"\"}",
                "[]",
                "{"
            })
    void unusableBodyChangesNothing(String body) {
        var before = everything();

        assertThat(browser.send(HttpMethod.POST, APPLICATIONS, body).status()).isEqualTo(400);

        assertThat(everything()).isEqualTo(before);
    }

    /** Unknown fields are ignored, as everywhere in the API. */
    @Test
    void clientDecidesNothingElse() {
        var body = new HashMap<>(shop("Tiệm May An"));
        body.putAll(Map.of(
                "id",
                UUID.randomUUID(),
                "slug",
                "chosen",
                "status",
                "ACTIVE",
                "role",
                "SELLER",
                "roles",
                List.of("SELLER"),
                "sellerGrant",
                UUID.randomUUID(),
                "reviewRevision",
                7,
                "version",
                7));
        body.put("decisionReason", REASON);
        body.put("proposedName", "Other");
        var before = List.of(roles(), sessionContent());

        var applied = send(browser, HttpMethod.POST, APPLICATIONS, body);

        assertThat(applied.status()).isEqualTo(201);
        assertThat(applied.json()).isEqualTo(expected("Tiệm May An", "tiem-may-an", "PENDING", 1, 0));
        assertThat(List.of(roles(), sessionContent())).isEqualTo(before);
    }

    @Test
    void bodyIsLimited() {
        var body = JsonMapper.shared().writeValueAsString(shop("Shop"));
        var before = everything();

        var tooLarge = browser.send(HttpMethod.POST, APPLICATIONS, body + " ".repeat(64 * 1024 - body.length() + 1));
        assertRefused(tooLarge, 413, "CONTENT_TOO_LARGE");
        assertThat(everything()).isEqualTo(before);

        assertThat(browser.send(HttpMethod.POST, APPLICATIONS, body + " ".repeat(64 * 1024 - body.length()))
                        .status())
                .isEqualTo(201);
    }

    // Together or not at all

    @Test
    void shopAndHistoryExistTogetherOrNotAtAll() {
        var nothing = everything();
        refusingHistory(() -> assertRefused(apply(browser, "Shop"), 500, "INTERNAL_ERROR"));
        assertThat(everything()).isEqualTo(nothing);
        assertRefused(own(browser), 404, "NOT_FOUND");

        assertThat(apply(browser, "Shop").status()).isEqualTo(201);
        decide(account, "REJECTED");
        var rejected = everything();
        refusingHistory(() -> assertRefused(apply(browser, "Other"), 500, "INTERNAL_ERROR"));
        assertThat(everything()).isEqualTo(rejected);
        assertThat(apply(browser, "Other").json()).containsEntry("reviewRevision", 2);
    }

    private void refusingHistory(Runnable action) {
        owner.execute("ALTER TABLE shop_history ADD CONSTRAINT refused CHECK (false) NOT VALID");
        try {
            action.run();
        } finally {
            owner.execute("ALTER TABLE shop_history DROP CONSTRAINT refused");
        }
    }

    /** Neither "you have no shop" nor "you are a guest". */
    @Test
    void failureOfTheDatabaseIsNoAnswer() {
        owner.execute("ALTER TABLE shop RENAME TO gone");
        try {
            assertRefused(own(browser), 500, "INTERNAL_ERROR");
            assertRefused(apply(browser, "Shop"), 500, "INTERNAL_ERROR");
        } finally {
            owner.execute("ALTER TABLE gone RENAME TO shop");
        }
        assertThat(shops()).isEmpty();
        assertLoggedIn(browser.me());
    }
}
