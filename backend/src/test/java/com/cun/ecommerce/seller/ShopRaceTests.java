package com.cun.ecommerce.seller;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;

/** SH-01 and the other applications at the same time. Where the order matters, it comes from locks, never from waiting a while. */
@Tag("database")
class ShopRaceTests extends ShopTestBase {

    private static final int REQUESTS = 10;

    /** Also shows that nothing ended with 500, which would be the answer to a deadlock or a duplicate. */
    private static void assertOneOf(List<Answer> answers) {
        var expected = new ArrayList<>(Collections.nCopies(REQUESTS - 1, "409 SHOP_EXISTS"));
        expected.add("201 null");
        assertThat(answers)
                .extracting(it -> it.status() + " " + it.json().get("code"))
                .containsExactlyInAnyOrderElementsOf(expected);
    }

    private void assertOneShop() {
        assertThat(events()).singleElement().asString().startsWith("APPLIED - PENDING 1 ");
        assertThat(sql.queryForList("SELECT owner_user_id FROM shop", UUID.class))
                .containsExactly(account);
        assertThat(sql.queryForList("SELECT role FROM user_role", String.class)).containsExactly("CUSTOMER");
    }

    /** All start together, with a new account in each round. Equal names and different ones. */
    @RepeatedTest(20)
    void tenApplicationsOfOneAccount() throws Exception {
        var answers = parallel(REQUESTS, number -> apply(copy(browser), number % 2 == 0 ? "Same" : "Shop " + number));

        assertOneOf(answers);
        assertOneShop();
    }

    /**
     * The worst moment: all ten have seen that there is no shop and now wait in their INSERT for a row that is not committed yet.
     * If that row is undone, they compete for its place.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void tenApplicationsThatHaveAllFoundNoShop(boolean other) {
        var running = asOwner.execute(status -> {
            owner.update(
                    "INSERT INTO shop (owner_user_id, slug, name, description) VALUES (?, 'earlier', 'Earlier', '')",
                    account);
            var started = new ArrayList<CompletableFuture<Answer>>();
            for (int i = 0; i < REQUESTS; i++) {
                var name = "Shop " + i;
                var tab = copy(browser);
                started.add(CompletableFuture.supplyAsync(() -> apply(tab, name), THREADS));
            }
            awaitLocks(REQUESTS);
            if (!other) {
                status.setRollbackOnly();
            }
            return started;
        });
        var answers = finish(running);

        if (other) {
            assertThat(answers).extracting(Answer::status).containsOnly(409);
            assertThat(shops()).hasSize(1);
            assertThat(history()).isEmpty();
        } else {
            assertOneOf(answers);
            assertOneShop();
        }
    }

    /** Different accounts do not stop each other, and each gets a slug of its own. */
    @RepeatedTest(5)
    void tenAccountsWithTheSameName() throws Exception {
        var browsers = new ArrayList<Browser>();
        for (int i = 0; i < REQUESTS; i++) {
            var email = "customer" + i + "@example.test";
            account(email, HASH);
            browsers.add(login(email));
        }

        var answers = parallel(REQUESTS, number -> apply(browsers.get(number), "Tiệm May An"));

        assertThat(answers).extracting(Answer::status).containsOnly(201);
        var slugs = answers.stream().map(it -> (String) it.json().get("slug")).toList();
        assertThat(slugs).doesNotHaveDuplicates().containsOnlyOnce("tiem-may-an");
        assertThat(slugs).allMatch(it -> it.matches("tiem-may-an(-[a-z0-9]{6})?"));
        assertThat(events()).hasSize(REQUESTS);
    }

    @RepeatedTest(10)
    void rejectedShopAppliesOnlyOnceAgain() throws Exception {
        apply(browser, "First");
        decide(account, "REJECTED");

        var answers = parallel(REQUESTS, number -> apply(copy(browser), "Again " + number));

        assertOneOf(answers);
        assertThat(sql.queryForObject(
                        "SELECT concat_ws(' ', status, review_revision, version, slug) FROM shop", String.class))
                .isEqualTo("PENDING 2 2 first");
        assertThat(events()).hasSize(3).last().asString().startsWith("APPLIED REJECTED PENDING 2 Again ");
    }

    /** The request has passed the first check of its session and waits; then the session is revoked. Nothing is written. */
    @ParameterizedTest
    @CsvSource({
        "false, security_version = security_version + 1",
        "false, status = 'LOCKED'",
        "true, security_version = security_version + 1",
        "true, status = 'LOCKED'"
    })
    void revocationStopsAnApplicationThatIsAlreadyRunning(boolean rejected, String revocation) {
        if (rejected) {
            apply(browser, "First");
            decide(account, "REJECTED");
        }
        var before = List.of(shops(), history());

        var answers = whileLocked(
                List.of(() -> apply(copy(browser), "Late")), () -> sql.update("UPDATE user_account SET " + revocation));

        assertRefused(answers.getFirst(), 401, "UNAUTHENTICATED");
        // The browser may have a new session meanwhile.
        assertThat(cookiesOf(answers.getFirst())).isEmpty();
        assertThat(List.of(shops(), history())).isEqualTo(before);
    }

    /** The other order: the application holds the account and waits for the shop, so the change of the password waits for it. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void applicationBeforeANewPasswordIsComplete(boolean reset) {
        apply(browser, "First");
        decide(account, "REJECTED");
        var link = newToken(account);

        var running = asOwner.execute(status -> {
            owner.queryForList("SELECT id FROM shop FOR NO KEY UPDATE");
            var again = CompletableFuture.supplyAsync(() -> apply(copy(browser), "Again"), THREADS);
            awaitLocks(1);
            var change = CompletableFuture.supplyAsync(
                    () -> reset
                            ? reset(link, NEW_PASSWORD)
                            : send(
                                    copy(browser),
                                    HttpMethod.PUT,
                                    "/api/v1/me/password",
                                    java.util.Map.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD)),
                    THREADS);
            awaitLocks(2);
            return List.of(again, change);
        });
        var answers = finish(running);

        assertThat(answers).extracting(Answer::status).containsExactly(201, 204);
        assertThat(version()).isEqualTo(1);
        assertThat(events()).hasSize(3);
        assertRefused(own(browser), 401, "UNAUTHENTICATED");
    }

    /** No order is fixed here. Whatever happens first, both end, and the shop fits its history. */
    @RepeatedTest(10)
    void applicationsAndANewPasswordEndWithoutADeadlock() throws Exception {
        var link = newToken(account);

        var answers =
                parallel(REQUESTS, number -> number == 0 ? reset(link, NEW_PASSWORD) : apply(copy(browser), "Shop"));

        assertThat(answers.getFirst().status()).isEqualTo(204);
        assertThat(answers.subList(1, REQUESTS))
                .extracting(Answer::status)
                .allMatch(it -> List.of(201, 401, 409).contains(it));
        var applied = (int) answers.stream().filter(it -> it.status() == 201).count();
        assertThat(applied).isLessThanOrEqualTo(1);
        assertThat(shops()).hasSize(applied);
        assertThat(history()).hasSize(applied);
    }

    private static List<Answer> finish(List<CompletableFuture<Answer>> running) {
        return running.stream()
                .map(it -> it.orTimeout(20, TimeUnit.SECONDS).join())
                .toList();
    }
}
