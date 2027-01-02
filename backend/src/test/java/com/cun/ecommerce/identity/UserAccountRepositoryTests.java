package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cun.ecommerce.common.Role;
import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import com.cun.fixture.TestDatabase;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

/** What Hibernate really stores and reads, as the role cun_app. */
@Tag("database")
@SpringBootTest
class UserAccountRepositoryTests {

    @Autowired
    UserAccountRepository accounts;

    @Autowired
    JdbcTemplate sql;

    @Autowired
    EntityManager entityManager;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    Flyway flyway;

    @DynamicPropertySource
    static void databaseOfThisRun(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    /** The application may not delete accounts, so the owner of the tables does it. */
    @AfterEach
    void removeAccounts() {
        new JdbcTemplate(flyway.getConfiguration().getDataSource())
                .execute("TRUNCATE user_account, user_role, password_reset_token, address, shop_history, shop");
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    /** Without a transaction around it, so the second object really comes from the database, and the roles are loaded. */
    @Test
    void accountIsStoredAndFoundAgain() {
        var before = databaseTime();
        var saved = new UserAccount("an@example.test", "{bcrypt}invented", "Ẩn Nguyễn", Role.CUSTOMER);
        accounts.insert(saved);

        var found = accounts.findByEmail("an@example.test").orElseThrow();

        assertThat(found).isNotSameAs(saved).isEqualTo(saved);
        assertThat(found.getId().version()).isEqualTo(7);
        assertThat(found.getEmail()).isEqualTo("an@example.test");
        assertThat(found.getPasswordHash()).isEqualTo("{bcrypt}invented");
        assertThat(found.getDisplayName()).isEqualTo("Ẩn Nguyễn");
        assertThat(found.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(found.getSecurityVersion()).isZero();
        assertThat(found.getRoles()).containsExactly(Role.CUSTOMER);
        assertThat(found.getCreatedAt()).isBetween(before, databaseTime()).isEqualTo(found.getUpdatedAt());
        assertThat(accounts.findById(saved.getId())).contains(found);
        assertThat(accounts.findById(saved.getId()).orElseThrow().getRoles()).containsExactly(Role.CUSTOMER);
    }

    /** persist() alone would accept the first one silently and save its changed name. */
    @Test
    void onlyNewAccountsCanBeInserted() {
        var id = insertAccount();
        var detached = accounts.findById(id).orElseThrow();
        ReflectionTestUtils.setField(detached, "displayName", "Changed");

        assertRefused(() ->
                transaction.executeWithoutResult(status -> accounts.insert(entityManager.find(UserAccount.class, id))));
        assertRefused(() -> transaction.executeWithoutResult(
                status -> accounts.insertIfEmailIsFree(entityManager.find(UserAccount.class, id))));
        assertRefused(() -> accounts.insert(detached));
        assertRefused(() -> accounts.insertIfEmailIsFree(detached));

        assertThat(sql.queryForList("SELECT display_name FROM user_account", String.class))
                .containsExactly("An");
    }

    private static void assertRefused(org.assertj.core.api.ThrowableAssert.ThrowingCallable insertion) {
        assertThatThrownBy(insertion)
                .hasStackTraceContaining("Only a new account can be inserted, not UserAccount[")
                .hasMessageNotContaining("example.test");
    }

    @Test
    void freeAddressIsInsertedAndATakenOneIsNot() {
        var id = accounts.insertIfEmailIsFree(
                        new UserAccount("an@example.test", "{bcrypt}invented", "Ẩn", Role.CUSTOMER))
                .orElseThrow();

        assertThat(accounts.insertIfEmailIsFree(
                        new UserAccount("an@example.test", "{bcrypt}other", "Other", Role.CUSTOMER)))
                .isEmpty();

        var found = accounts.findByEmail("an@example.test").orElseThrow();
        assertThat(found.getId()).isEqualTo(id);
        assertThat(id.version()).isEqualTo(7);
        assertThat(found.getPasswordHash()).isEqualTo("{bcrypt}invented");
        assertThat(found.getDisplayName()).isEqualTo("Ẩn");
        assertThat(found.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(found.getRoles()).containsExactly(Role.CUSTOMER);
        assertThat(sql.queryForObject("SELECT count(*) FROM user_role", Integer.class))
                .isEqualTo(1);
    }

    /** Only the unique address means "taken". Any other broken rule stays an error. */
    @Test
    void otherBrokenRulesAreErrors() {
        assertThatThrownBy(() -> accounts.insertIfEmailIsFree(
                        new UserAccount("an@example.test", "no hash", "An", Role.CUSTOMER)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_account_password_hash_encoded");
        assertThat(accounts.findByEmail("an@example.test")).isEmpty();
    }

    @Test
    void unknownAccountIsNotFound() {
        assertThat(accounts.findByEmail("nobody@example.test")).isEmpty();
        assertThat(accounts.findById(UUID.randomUUID())).isEmpty();
    }

    /** Statuses and roles that other code will write, read as Java values. */
    @Test
    void everyStoredStatusAndRoleCanBeRead() {
        var id = insertAccount();
        for (var role : new Role[] {Role.SELLER, Role.ADMIN}) {
            sql.update("INSERT INTO user_role (user_id, role) VALUES (?, ?)", id, role.name());
        }
        sql.update("UPDATE user_account SET status = ?, security_version = 7 WHERE id = ?", "LOCKED", id);

        var found = accounts.findById(id).orElseThrow();

        assertThat(found.getRoles()).containsExactlyInAnyOrder(Role.values());
        assertThat(found.getStatus()).isEqualTo(AccountStatus.LOCKED);
        assertThat(found.getSecurityVersion()).isEqualTo(7);
    }

    /** Hibernate writes all columns that it may update. It must not write back an old version (V1 in M2_PLAN.md). */
    @Test
    void savingAnotherChangeDoesNotUndoARevocation() {
        var id = insertAccount();

        transaction.executeWithoutResult(status -> {
            var account = entityManager.find(UserAccount.class, id);
            sql.update("UPDATE user_account SET security_version = security_version + 1 WHERE id = ?", id);
            ReflectionTestUtils.setField(account, "displayName", "Bình");
            // As if a careless method had changed it.
            ReflectionTestUtils.setField(account, "securityVersion", 0);
        });

        var found = accounts.findById(id).orElseThrow();
        assertThat(found.getDisplayName()).isEqualTo("Bình");
        assertThat(found.getSecurityVersion()).isEqualTo(1);
        assertThat(found.getUpdatedAt()).isAfter(found.getCreatedAt());
    }

    private UUID insertAccount() {
        var account = new UserAccount("an@example.test", "{bcrypt}invented", "An", Role.CUSTOMER);
        accounts.insert(account);
        return account.getId();
    }

    private Instant databaseTime() {
        return sql.queryForObject("SELECT clock_timestamp()", java.time.OffsetDateTime.class)
                .toInstant();
    }
}
