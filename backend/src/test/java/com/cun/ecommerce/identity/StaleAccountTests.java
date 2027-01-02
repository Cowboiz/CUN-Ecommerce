package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cun.ecommerce.common.Role;
import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import com.cun.fixture.TestDatabase;
import jakarta.persistence.EntityManager;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An account is read, then another transaction changes it and commits, then the old object is saved with a new display name. The
 * order is fixed by the transactions themselves: the second one runs, on its own connection, between two lines of the
 * first.
 */
@Tag("database")
@SpringBootTest
class StaleAccountTests {

    /** What another transaction commits in between. */
    enum Change {
        NEW_PASSWORD("UPDATE user_account SET password_hash = '{bcrypt}new', security_version = security_version + 1"),
        LOCK("UPDATE user_account SET status = 'LOCKED', security_version = security_version + 1"),
        ROLE_ADDED("INSERT INTO user_role (user_id, role) SELECT id, 'ADMIN' FROM user_account"),
        ROLE_REMOVED("DELETE FROM user_role WHERE role = 'SELLER'");

        final String sql;

        Change(String sql) {
            this.sql = sql;
        }
    }

    @Autowired
    UserAccountRepository accounts;

    @Autowired
    JdbcTemplate sql;

    @Autowired
    EntityManager entityManager;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    Flyway flyway;

    /** The application may not remove roles or accounts yet, so the owner of the tables does it. */
    JdbcTemplate owner;

    TransactionTemplate transaction;
    UUID id;

    @DynamicPropertySource
    static void databaseOfThisRun(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @BeforeEach
    void customerAndSeller() {
        owner = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        transaction = new TransactionTemplate(transactions);
        var account = new UserAccount("an@example.test", "{bcrypt}old", "Old name", Role.CUSTOMER);
        accounts.insert(account);
        id = account.getId();
        sql.update("INSERT INTO user_role (user_id, role) VALUES (?, 'SELLER')", id);
    }

    @AfterEach
    void removeAccounts() {
        owner.execute("TRUNCATE user_account, user_role, password_reset_token, address, shop_history, shop");
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    @ParameterizedTest
    @EnumSource
    void managedAccountKeepsTheChange(Change change) {
        var expected = transaction.execute(status -> {
            var account = entityManager.find(UserAccount.class, id);
            assertThat(account.getRoles()).containsExactlyInAnyOrder(Role.CUSTOMER, Role.SELLER);
            var committed = commit(change);
            rename(account);
            return committed;
        });

        assertOnlyTheNameChanged(expected);
    }

    @ParameterizedTest
    @EnumSource
    void mergedAccountKeepsTheChange(Change change) {
        var detached = accounts.findById(id).orElseThrow();
        var expected = commit(change);
        rename(detached);

        transaction.executeWithoutResult(status -> entityManager.merge(detached));

        assertOnlyTheNameChanged(expected);
    }

    /** What the application does. The statement names only the name, so an account that was read earlier does not matter. */
    @ParameterizedTest
    @EnumSource
    void renamingKeepsTheChange(Change change) {
        var detached = accounts.findById(id).orElseThrow();
        var expected = commit(change);

        accounts.rename(detached.getId(), "New name");

        assertOnlyTheNameChanged(expected);
    }

    /** Without a loaded set, Hibernate must not take "unknown" for "none". */
    @ParameterizedTest
    @EnumSource
    void mergedAccountWithoutLoadedRolesKeepsTheChange(Change change) {
        var detached = transaction.execute(status -> entityManager.find(UserAccount.class, id));
        var expected = commit(change);
        rename(detached);

        transaction.executeWithoutResult(status -> entityManager.merge(detached));

        assertOnlyTheNameChanged(expected);
    }

    /** Hibernate compares a merged set with the current rows only if it was changed or replaced. Both ways are tried. */
    @Test
    void mergedAccountCannotBringBackARemovedRole() {
        List<Consumer<UserAccount>> touches = List.of(
                account -> {
                    roles(account).remove(Role.CUSTOMER);
                    roles(account).add(Role.CUSTOMER);
                },
                account -> ReflectionTestUtils.setField(account, "roles", new HashSet<>(account.getRoles())));
        var stale = touches.stream()
                .map(touch -> {
                    var account = accounts.findById(id).orElseThrow();
                    touch.accept(account);
                    return account;
                })
                .toList();
        var expected = commit(Change.ROLE_REMOVED);

        for (var account : stale) {
            assertThatThrownBy(() -> transaction.executeWithoutResult(status -> entityManager.merge(account)))
                    .hasStackTraceContaining("mmutable collection");
            assertThat(row()).isEqualTo(expected);
        }
    }

    @Test
    void rolesOfALoadedAccountCannotBeChanged() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(status ->
                        roles(entityManager.find(UserAccount.class, id)).add(Role.ADMIN)))
                .hasStackTraceContaining("mmutable collection");

        assertThat(row()).containsEntry("roles", "CUSTOMER SELLER");
    }

    /** As if somebody had added setters: only SQL made for that purpose may change these columns. */
    @Test
    void protectedValuesOfTheObjectAreNeverWritten() {
        var expected = row();

        transaction.executeWithoutResult(status -> {
            var account = entityManager.find(UserAccount.class, id);
            rename(account);
            ReflectionTestUtils.setField(account, "passwordHash", "{bcrypt}other");
            ReflectionTestUtils.setField(account, "status", AccountStatus.LOCKED);
            ReflectionTestUtils.setField(account, "securityVersion", 9);
        });

        assertOnlyTheNameChanged(expected);
    }

    @Test
    void repositoryRefusesAnAccountThatWasLoaded() {
        var detached = accounts.findById(id).orElseThrow();
        var expected = row();
        rename(detached);

        assertThatThrownBy(() -> accounts.insert(detached)).isInstanceOf(InvalidDataAccessApiUsageException.class);

        assertThat(row()).isEqualTo(expected);
    }

    /** Runs in a transaction of its own and commits it. Returns the row as everybody sees it from then on. */
    private Map<String, Object> commit(Change change) {
        if (change == Change.ROLE_REMOVED) {
            assertThat(owner.update(change.sql)).isEqualTo(1);
        } else {
            var other = new TransactionTemplate(transactions);
            other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            other.executeWithoutResult(
                    status -> assertThat(sql.update(change.sql)).isEqualTo(1));
        }
        return row();
    }

    /** Read through the connection of the owner, so never from an open transaction of the test. */
    private Map<String, Object> row() {
        return owner.queryForMap("""
                SELECT display_name, password_hash, status, security_version,
                       (SELECT string_agg(role, ' ' ORDER BY role) FROM user_role WHERE user_id = id) AS roles
                  FROM user_account""");
    }

    /** The new name proves that the old object was really written. */
    private void assertOnlyTheNameChanged(Map<String, Object> expected) {
        expected.put("display_name", "New name");
        assertThat(row()).isEqualTo(expected);
    }

    private static void rename(UserAccount account) {
        ReflectionTestUtils.setField(account, "displayName", "New name");
    }

    @SuppressWarnings("unchecked")
    private static Set<Role> roles(UserAccount account) {
        return (Set<Role>) ReflectionTestUtils.getField(account, "roles");
    }
}
