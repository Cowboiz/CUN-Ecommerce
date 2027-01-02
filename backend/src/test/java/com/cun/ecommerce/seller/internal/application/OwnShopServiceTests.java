package com.cun.ecommerce.seller.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.identity.IdentityApi;
import com.cun.ecommerce.seller.ShopTestBase;
import com.cun.ecommerce.seller.internal.domain.Shop;
import com.cun.ecommerce.seller.internal.persistence.Shops;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.IllegalTransactionStateException;

/** Slugs that are taken, with endings that the test chooses, in a real PostgreSQL. */
@Tag("database")
class OwnShopServiceTests extends ShopTestBase {

    @Autowired
    IdentityApi identity;

    @Autowired
    Shops shops;

    private final AtomicInteger asked = new AtomicInteger();

    private Shop apply(String name, String... endings) {
        var service = new OwnShopService(identity, shops, () -> endings[asked.getAndIncrement() % endings.length]);
        return transaction.execute(status -> service.apply(new CurrentUser(account, 0, null), name, ""));
    }

    private void taken(String... slugs) {
        for (var slug : slugs) {
            var other = account(slug + "@example.test", HASH);
            sql.update(
                    "INSERT INTO shop (owner_user_id, slug, name, description) VALUES (?, ?, 'Other', '')",
                    other,
                    slug);
        }
    }

    /**
     * The first check of a request has passed, and then something changes. Without HTTP, because the filters would refuse the
     * request earlier: only the question inside the transaction is left here.
     */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "UPDATE user_account SET security_version = security_version + 1 | AuthenticationException",
                "UPDATE user_account SET status = 'LOCKED' | AuthenticationException",
                "DELETE FROM user_role | AccessDeniedException"
            })
    void transactionAsksForTheAccountAgain(String change, String refusal) {
        owner.update(change);

        var error = catchThrowable(() -> apply("Shop", "aaaaaa"));

        assertThat(error)
                .isInstanceOf(refusal.startsWith("Auth") ? AuthenticationException.class : AccessDeniedException.class);
        assertThat(shops()).isEmpty();
        assertThat(history()).isEmpty();
    }

    @Test
    void freeSlugHasNoEnding() {
        taken("tiem-may-an-aaaaaa");

        assertThat(apply("Tiệm May An", "aaaaaa").slug()).isEqualTo("tiem-may-an");
        assertThat(asked).hasValue(0);
    }

    @Test
    void takenSlugGetsTheNextFreeEnding() {
        taken("tiem-may-an", "tiem-may-an-aaaaaa", "tiem-may-an-bbbbbb");

        assertThat(apply("TIỆM MAY ÂN", "aaaaaa", "bbbbbb", "cccccc").slug()).isEqualTo("tiem-may-an-cccccc");
        // The transaction was good until its end: shop and history are stored.
        assertThat(events()).containsExactly("APPLIED - PENDING 1 TIỆM MAY ÂN t");
    }

    @Test
    void nameWithoutLettersGetsAnEndingAtOnce() {
        taken("shop-aaaaaa");

        assertThat(apply("\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00", "aaaaaa", "bbbbbb")
                        .slug())
                .isEqualTo("shop-bbbbbb");
    }

    @Test
    void longestSlugsStayInTheLimit() {
        taken("a".repeat(60));

        assertThat(apply("a".repeat(60), "bbbbbb").slug())
                .isEqualTo("a".repeat(53) + "-bbbbbb")
                .hasSize(60);
    }

    /** Never for ever, and nothing remains. */
    @Test
    void attemptsEnd() {
        taken("shop", "shop-aaaaaa");

        assertThatThrownBy(() -> apply("Shop", "aaaaaa"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("aaaaaa");

        assertThat(asked).hasValue(OwnShopService.SLUG_ATTEMPTS - 1);
        assertThat(shops()).hasSize(2);
        assertThat(history()).isEmpty();
    }

    /** Another account is just storing the same ending. This one waits, and then takes the next. */
    @Test
    void endingThatIsTakenAtTheSameMomentIsNoError() {
        taken("shop");
        var other = account("same@example.test", HASH);

        CompletableFuture<Shop> running = asOwner.execute(status -> {
            owner.update(
                    "INSERT INTO shop (owner_user_id, slug, name, description) VALUES (?, 'shop-aaaaaa', 'Other', '')",
                    other);
            var second = CompletableFuture.supplyAsync(() -> apply("Shop", "aaaaaa", "bbbbbb"), THREADS);
            awaitLocks(1);
            return second;
        });

        assertThat(running.orTimeout(20, TimeUnit.SECONDS).join().slug()).isEqualTo("shop-bbbbbb");
    }

    /** Also through the bean that the application uses. */
    @Test
    void repositoryChangesNothingWithoutATransaction() {
        for (var change : List.<Runnable>of(
                () -> shops.lock(account),
                () -> shops.add(account, "shop", "Shop", ""),
                () -> shops.applyAgain(account, "Shop", ""))) {
            assertThatThrownBy(change::run).isInstanceOf(IllegalTransactionStateException.class);
        }
    }
}
