package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.fixture.ApiClient;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Rights and locks for other modules (SE-04 and SE-11 in docs/M3_PLAN.md). The order of events comes from locks, never from waiting a while. */
@Tag("database")
class IdentityApiTests extends SellerTestBase {

    private static final String LOCK_NOT_AVAILABLE = "55P03";

    enum Check {
        CUSTOMER((api, user) -> api.requireCustomer(user)),
        SELLER((api, user) -> api.requireSeller(user)),
        ADMIN((api, user) -> api.requireAdmin(user));

        interface Call {
            void run(IdentityApi api, CurrentUser user);
        }

        final Call call;

        Check(Call call) {
            this.call = call;
        }
    }

    /** One account with every role, so that only the checked condition decides. */
    private CurrentUser all;

    @BeforeEach
    void allRoles() {
        sql.update("INSERT INTO user_role (user_id, role) VALUES (?, 'ADMIN')", account);
        approve();
        all = new CurrentUser(account, 0, storedGrant());
    }

    private void in(Consumer<IdentityApi> action) {
        transaction.executeWithoutResult(status -> action.accept(identity));
    }

    /** Stands for the change that the caller makes. Not in the account, which would need a stronger lock. */
    private void write(UUID by) {
        sql.update(
                "INSERT INTO audit_log (actor_type, action, target_type, target_id, details)"
                        + " VALUES ('COMMAND', 'PASSWORD_RESET', 'ACCOUNT', ?, '{}')",
                by);
    }

    private int written() {
        return sql.queryForObject("SELECT count(*) FROM audit_log WHERE actor_type = 'COMMAND'", Integer.class);
    }

    // Checks

    @Test
    void everyMethodNeedsATransaction() {
        List<Consumer<IdentityApi>> calls = List.of(
                api -> api.requireCustomer(all),
                api -> api.requireSeller(all),
                api -> api.requireAdmin(all),
                api -> api.lockForGrant(admin, account),
                api -> api.grantSeller(account),
                api -> api.displayNames(Set.of(account)));

        for (var call : calls) {
            assertThatThrownBy(() -> call.accept(identity)).isInstanceOf(IllegalTransactionStateException.class);
        }
    }

    @ParameterizedTest
    @EnumSource
    void onlyTheDatabaseDecides(Check check) {
        in(api -> check.call.run(api, all));

        // 401: this login has ended, or there is no such account.
        for (var user : List.of(
                new CurrentUser(account, 1, all.sellerGrant()),
                new CurrentUser(UUID.randomUUID(), 0, all.sellerGrant()))) {
            assertThatThrownBy(() -> in(api -> check.call.run(api, user))).isInstanceOf(AuthenticationException.class);
        }
        setStatus("LOCKED");
        assertThatThrownBy(() -> in(api -> check.call.run(api, all))).isInstanceOf(AuthenticationException.class);
        setStatus("ACTIVE");

        // 403: the role has gone.
        owner.update("DELETE FROM user_role WHERE user_id = ? AND role = ?", account, check.name());
        assertThatThrownBy(() -> in(api -> check.call.run(api, all))).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void sellerNeedsTheGrantOfTheSession() {
        for (var grant : new UUID[] {null, UUID.randomUUID()}) {
            assertThatThrownBy(() -> in(api -> api.requireSeller(new CurrentUser(account, 0, grant))))
                    .isInstanceOf(AccessDeniedException.class);
        }
        removeSeller();
        approve();
        assertThatThrownBy(() -> in(api -> api.requireSeller(all))).isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @EnumSource
    void databaseErrorIsNoAnswer(Check check) {
        owner.execute("ALTER TABLE user_role RENAME TO gone");
        try {
            assertThatThrownBy(() -> in(api -> check.call.run(api, all))).isInstanceOf(DataAccessException.class);
        } finally {
            owner.execute("ALTER TABLE gone RENAME TO user_role");
        }
    }

    @Test
    void displayNamesOfKnownAccounts() {
        sql.update("UPDATE user_account SET display_name = 'Bình' WHERE id = ?", admin.accountId());

        in(api -> {
            assertThat(api.displayNames(Set.of(account, admin.accountId(), UUID.randomUUID())))
                    .isEqualTo(Map.of(account, "An", admin.accountId(), "Bình"));
            assertThat(api.displayNames(Set.of())).isEmpty();
        });
    }

    // The grant

    @Test
    void grantIsMadeByTheDatabaseAndEndsNoSession() {
        removeSeller();
        assertLoggedIn(browser.login(EMAIL, PASSWORD));

        approve();

        assertDifferent(storedGrant().toString(), all.sellerGrant().toString());
        assertThat(version()).isZero();
        assertLoggedIn(browser.me());
    }

    @Test
    void grantNeedsTheLockOfTheSameTransactionAndAccount() {
        removeSeller();
        var other = account("other@example.test", HASH);

        assertThatThrownBy(() -> in(api -> api.grantSeller(account))).isInstanceOf(IllegalStateException.class);
        // Ended with its transaction.
        in(api -> assertThat(api.lockForGrant(admin, account)).isTrue());
        assertThatThrownBy(() -> in(api -> api.grantSeller(account))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> in(api -> {
                    api.lockForGrant(admin, other);
                    api.grantSeller(account);
                }))
                .isInstanceOf(IllegalStateException.class);
        // A lock that somebody took in another way proves nothing.
        assertThatThrownBy(() -> in(api -> {
                    lockAccount();
                    api.grantSeller(account);
                }))
                .isInstanceOf(IllegalStateException.class);
        // An inner transaction of its own.
        var inner = new TransactionTemplate(transaction.getTransactionManager());
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThatThrownBy(() -> in(api -> {
                    api.lockForGrant(admin, account);
                    inner.executeWithoutResult(status -> api.grantSeller(account));
                }))
                .isInstanceOf(IllegalStateException.class);

        setStatus("LOCKED");
        assertThatThrownBy(() -> in(api -> {
                    assertThat(api.lockForGrant(admin, account)).isFalse();
                    api.grantSeller(account);
                }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(sql.queryForObject("SELECT count(*) FROM user_role WHERE role = 'SELLER'", Integer.class))
                .isZero();
    }

    @Test
    void onlyAnAdminMayGrantAndNotToThemself() {
        var customer = new CurrentUser(account("customer@example.test", HASH), 0, null);

        in(api -> assertThat(api.lockForGrant(admin, UUID.randomUUID())).isFalse());
        assertThatThrownBy(() -> in(api -> api.lockForGrant(customer, account)))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> in(api -> api.lockForGrant(new CurrentUser(admin.accountId(), 1, null), account)))
                .isInstanceOf(AuthenticationException.class);
        transaction.executeWithoutResult(status -> {
            assertThatThrownBy(() -> identity.lockForGrant(all, account)).isInstanceOf(IllegalArgumentException.class);
            assertThat(canLock(account, "FOR UPDATE")).as("nothing was locked").isTrue();
            assertThat(status.isRollbackOnly())
                    .as("a caller that catches the error cannot commit")
                    .isTrue();
            // Otherwise the commit would be an error, as it should be.
            status.setRollbackOnly();
        });
    }

    // Modes and order of the locks

    /** From another connection, without waiting. */
    private boolean canLock(UUID id, String mode) {
        return CompletableFuture.supplyAsync(
                        () -> {
                            try {
                                sql.queryForList("SELECT id FROM user_account WHERE id = ? " + mode + " NOWAIT", id);
                                return true;
                            } catch (DataAccessException error) {
                                assertThat(((SQLException) error.getMostSpecificCause()).getSQLState())
                                        .isEqualTo(LOCK_NOT_AVAILABLE);
                                return false;
                            }
                        },
                        THREADS)
                .orTimeout(20, TimeUnit.SECONDS)
                .join();
    }

    private void assertShared(UUID id) {
        assertThat(canLock(id, "FOR SHARE")).as("others may check too").isTrue();
        assertThat(canLock(id, "FOR NO KEY UPDATE")).as("a change must wait").isFalse();
    }

    private void assertExclusive(UUID id) {
        assertThat(canLock(id, "FOR SHARE")).as("a check must wait").isFalse();
        // Otherwise a new address or link of this account would wait too.
        assertThat(canLock(id, "FOR KEY SHARE")).as("a reference need not").isTrue();
    }

    private void assertFree(UUID id) {
        assertThat(canLock(id, "FOR UPDATE")).as("free").isTrue();
    }

    @ParameterizedTest
    @EnumSource
    void checkHoldsTheAccountUntilTheEnd(Check check) {
        in(api -> {
            check.call.run(api, all);
            assertShared(account);
        });
        assertFree(account);
    }

    /** Two admins and one account between their IDs, so both orders of the pair occur. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void grantLocksEachAccountInItsOwnModeAndTheLowerFirst(boolean adminIsLower) throws Exception {
        // PostgreSQL puts the second last. For Java it is the first, because its highest bit is the sign.
        var low = UUID.fromString("0193f0a1-0000-7000-8000-000000000001");
        var high = UUID.fromString("f193f0a1-0000-7000-8000-000000000001");
        assertThat(high).isLessThan(low);
        for (var id : List.of(low, high)) {
            sql.update(
                    "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (?, ?, ?, 'An')",
                    id,
                    id + "@example.test",
                    HASH);
        }
        var adminId = adminIsLower ? low : high;
        var ownerId = adminIsLower ? high : low;
        sql.update("INSERT INTO user_role (user_id, role) VALUES (?, 'ADMIN')", adminId);
        var user = new CurrentUser(adminId, 0, null);

        in(api -> {
            assertThat(api.lockForGrant(user, ownerId)).isTrue();
            assertShared(adminId);
            assertExclusive(ownerId);
            api.grantSeller(ownerId);
            assertExclusive(ownerId);
        });

        CompletableFuture<Void> waiting = transaction.execute(status -> {
            sql.queryForList("SELECT id FROM user_account WHERE id = ? FOR UPDATE", low);
            var running = CompletableFuture.runAsync(() -> in(api -> api.lockForGrant(user, ownerId)), THREADS);
            waitFor(1);
            // It waits for the lower one and holds nothing yet.
            assertFree(high);
            return running;
        });
        result(waiting);
    }

    @Test
    void postgresHasTheOrderOfTheText() {
        var ids = IntStream.range(0, 300).mapToObj(number -> UUID.randomUUID()).toList();

        assertThat(sql.queryForList(
                        "SELECT id FROM unnest(string_to_array(?, ',')::uuid[]) AS id ORDER BY id",
                        UUID.class,
                        String.join(",", ids.stream().map(UUID::toString).toList())))
                .isEqualTo(ids.stream()
                        .sorted(Comparator.comparing(UUID::toString))
                        .toList());
    }

    // Together

    /**
     * The second admin must wait at the account. If both could hold it and ask for more later, each would wait for the other,
     * and PostgreSQL would end one of them with 40P01.
     */
    @Test
    void twoAdminsForOneOwner() throws Exception {
        removeSeller();
        var second = admin("second@example.test");
        var secondHasTheLock = new CountDownLatch(1);

        CompletableFuture<Void> later = transaction.execute(status -> {
            assertThat(identity.lockForGrant(admin, account)).isTrue();
            var running = CompletableFuture.runAsync(
                    () -> in(api -> {
                        assertThat(api.lockForGrant(second, account)).isTrue();
                        secondHasTheLock.countDown();
                        api.grantSeller(account);
                    }),
                    THREADS);
            waitFor(1);
            assertThat(secondHasTheLock.getCount())
                    .as("the second waits before it holds the account")
                    .isEqualTo(1);
            identity.grantSeller(account);
            return running;
        });

        // The state of the shop will tell the second admin (M3-03). Until then the database refuses a second role.
        assertThatThrownBy(() -> result(later)).isInstanceOf(DuplicateKeyException.class);
        assertThat(storedGrant()).isNotNull();
    }

    /** Each admin decides about the other. Both take the lower account first, whoever is the admin. */
    @Test
    void twoAdminsForEachOther() throws Exception {
        var second = admin("second@example.test");
        var ids = List.of(admin.accountId(), second.accountId()).stream()
                .sorted(Comparator.comparing(UUID::toString))
                .toList();

        var both = transaction.execute(status -> {
            sql.queryForList("SELECT id FROM user_account WHERE id = ? FOR UPDATE", ids.getFirst());
            var first = CompletableFuture.runAsync(
                    () -> in(api -> {
                        api.lockForGrant(admin, second.accountId());
                        api.grantSeller(second.accountId());
                    }),
                    THREADS);
            waitFor(1);
            var other = CompletableFuture.runAsync(
                    () -> in(api -> {
                        api.lockForGrant(second, admin.accountId());
                        api.grantSeller(admin.accountId());
                    }),
                    THREADS);
            waitFor(2);
            assertFree(ids.getLast());
            return List.of(first, other);
        });
        for (var running : both) {
            result(running);
        }

        assertThat(sql.queryForObject(
                        "SELECT count(*) FROM user_role WHERE role = 'SELLER' AND user_id IN (?, ?)",
                        Integer.class,
                        ids.getFirst(),
                        ids.getLast()))
                .isEqualTo(2);
    }

    /** The same without any help: whatever the order, nobody gets an error. */
    @Test
    void manyAdminsForEachOther() throws Exception {
        var second = admin("second@example.test");

        var done = parallel(8, number -> {
            for (int i = 0; i < 25; i++) {
                in(api -> assertThat(
                                number % 2 == 0
                                        ? api.lockForGrant(admin, second.accountId())
                                        : api.lockForGrant(second, admin.accountId()))
                        .isTrue());
            }
            return true;
        });

        assertThat(done).hasSize(8);
    }

    enum Event {
        RESET,
        PASSWORD_CHANGE,
        APPROVAL
    }

    private ApiClient.Answer start(Event event) {
        return switch (event) {
            case RESET -> reset(newToken(account), NEW_PASSWORD);
            case PASSWORD_CHANGE -> changePassword(browser, PASSWORD, NEW_PASSWORD);
            case APPROVAL -> {
                approve();
                yield null;
            }
        };
    }

    /** SE-04: the action has checked its rights, so it is completed. Then the change, which ends the login. */
    @ParameterizedTest
    @EnumSource
    void changeWaitsForARunningAction(Event event) throws Exception {
        if (event == Event.APPROVAL) {
            removeSeller();
        }
        browser.login(EMAIL, PASSWORD);
        browser.me();

        CompletableFuture<ApiClient.Answer> change = transaction.execute(status -> {
            identity.requireAdmin(all);
            var running = CompletableFuture.supplyAsync(() -> start(event), THREADS);
            waitFor(1);
            write(account);
            return running;
        });

        var answer = result(change);
        if (answer != null) {
            assertThat(answer.status()).isEqualTo(204);
        }
        assertThat(written()).isEqualTo(1);
        assertThat(version()).isEqualTo(event == Event.APPROVAL ? 0 : 1);
        if (event != Event.APPROVAL) {
            assertThatThrownBy(() -> in(api -> api.requireAdmin(all))).isInstanceOf(AuthenticationException.class);
        }
    }

    /** SE-04: the action waits for the change and sees it. Nothing is written. */
    @ParameterizedTest
    @EnumSource
    void actionWaitsForARunningChange(Check check) throws Exception {
        CompletableFuture<Void> action = transaction.execute(status -> {
            lockAccount();
            var running = CompletableFuture.runAsync(
                    () -> in(api -> {
                        check.call.run(api, all);
                        write(account);
                    }),
                    THREADS);
            waitFor(1);
            sql.update("UPDATE user_account SET security_version = security_version + 1 WHERE id = ?", account);
            return running;
        });

        assertThatThrownBy(() -> result(action)).isInstanceOf(AuthenticationException.class);
        assertThat(written()).isZero();
    }

    /** As M7 will remove a role: the account first. Here without a new version, so that the role itself must be looked at. */
    @ParameterizedTest
    @EnumSource
    void actionSeesARoleThatIsRemovedMeanwhile(Check check) throws Exception {
        var asOwner = new TransactionTemplate(new JdbcTransactionManager(owner.getDataSource()));
        CompletableFuture<Void> action = asOwner.execute(status -> {
            owner.queryForList("SELECT id FROM user_account WHERE id = ? FOR NO KEY UPDATE", account);
            var running = CompletableFuture.runAsync(
                    () -> in(api -> {
                        check.call.run(api, all);
                        write(account);
                    }),
                    THREADS);
            waitFor(1);
            owner.update("DELETE FROM user_role WHERE user_id = ? AND role = ?", account, check.name());
            return running;
        });

        assertThatThrownBy(() -> result(action)).isInstanceOf(AccessDeniedException.class);
        assertThat(written()).isZero();
    }

    /** Why the strongest mode comes first: this is what two admins would run into otherwise. */
    @Test
    void postgresEndsTwoTransactionsThatAskForMoreLater() throws Exception {
        var bothShare = new CyclicBarrier(2);

        var states = parallel(2, number -> {
            var error = catchThrowableOfType(
                    DataAccessException.class,
                    () -> in(api -> {
                        sql.queryForList("SELECT id FROM user_account WHERE id = ? FOR SHARE", account);
                        try {
                            bothShare.await(20, TimeUnit.SECONDS);
                        } catch (Exception failure) {
                            throw new IllegalStateException(failure);
                        }
                        lockAccount();
                    }));
            return error == null ? "done" : ((SQLException) error.getMostSpecificCause()).getSQLState();
        });

        assertThat(states).containsExactlyInAnyOrder("done", "40P01");
    }
}
