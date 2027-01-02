package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.common.Role;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** What needs no database: which roles a session has, the order of two accounts, and what is never printed. */
class AccountRightsTests {

    private static final UUID GRANT = UUID.randomUUID();

    private static UserAccount account(UUID grant, Role... more) {
        var account = new UserAccount("an@example.test", "{bcrypt}invented", "An", Role.CUSTOMER);
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(account, "sellerGrant", grant);
        @SuppressWarnings("unchecked")
        var roles = (Set<Role>) ReflectionTestUtils.getField(account, "roles");
        roles.addAll(List.of(more));
        return account;
    }

    @Test
    void sellerCountsOnlyWithTheGrantOfTheLogin() {
        var seller = account(GRANT, Role.SELLER);

        assertThat(AccountDetails.of(seller, GRANT).roles()).containsExactlyInAnyOrder(Role.CUSTOMER, Role.SELLER);
        assertThat(AccountDetails.of(seller, null).roles()).containsExactly(Role.CUSTOMER);
        assertThat(AccountDetails.of(seller, UUID.randomUUID()).roles()).containsExactly(Role.CUSTOMER);
        // A role without a grant cannot exist in the database. Two missing values are still no proof.
        assertThat(AccountDetails.of(account(null, Role.SELLER), null).roles()).containsExactly(Role.CUSTOMER);
        // The role was removed.
        assertThat(AccountDetails.of(account(null), GRANT).roles()).containsExactly(Role.CUSTOMER);
        // The other roles do not depend on it.
        assertThat(AccountDetails.of(account(null, Role.ADMIN), null).roles())
                .containsExactlyInAnyOrder(Role.CUSTOMER, Role.ADMIN);
    }

    /** The hexadecimal text has the order of the bytes. IdentityApiTests shows that PostgreSQL has it too. */
    @Test
    void accountsHaveTheOrderOfTheirBytes() {
        var ids = IntStream.range(0, 300).mapToObj(number -> UUID.randomUUID()).toList();

        assertThat(ids.stream().sorted(AccountRights::compareLikePostgres).toList())
                .isEqualTo(ids.stream()
                        .sorted(Comparator.comparing(UUID::toString))
                        .toList())
                // Otherwise this test would prove nothing.
                .isNotEqualTo(ids.stream().sorted().toList());
        assertThat(AccountRights.compareLikePostgres(GRANT, GRANT)).isZero();
    }

    @Test
    void grantIsNeverPrinted() {
        var user = new CurrentUser(UUID.randomUUID(), 0, GRANT);
        var login = new LoginService.Login(AccountDetails.of(account(GRANT, Role.SELLER), GRANT), user);

        assertThat(user.toString()).contains(user.accountId().toString());
        for (var text : List.of(user, login, login.account(), account(GRANT, Role.SELLER))) {
            assertThat(text.toString().contains(GRANT.toString()))
                    .as("grant is visible in %s", text.getClass().getSimpleName())
                    .isFalse();
        }
    }
}
