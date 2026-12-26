package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.identity.internal.domain.Role;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class UserAccountTests {

    @Test
    void textShowsNothingButTheId() {
        var account = account();
        ReflectionTestUtils.setField(account, "id", new UUID(0, 1));

        assertThat(account).hasToString("UserAccount[00000000-0000-0000-0000-000000000001]");
    }

    @Test
    void accountsAreEqualByIdOnly() {
        var first = account();
        var second = account();
        assertThat(first).isNotEqualTo(second).isEqualTo(first);

        var known = new HashSet<>(List.of(first));
        ReflectionTestUtils.setField(first, "id", new UUID(0, 1));
        ReflectionTestUtils.setField(second, "id", new UUID(0, 1));

        assertThat(first).isEqualTo(second);
        assertThat(known).as("still found after it got its ID").contains(first);
    }

    @Test
    void rolesCannotBeChangedFromOutside() {
        var roles = account().getRoles();

        assertThat(roles).containsExactly(Role.CUSTOMER);
        assertThat(roles).isUnmodifiable();
    }

    private static UserAccount account() {
        return new UserAccount("an@example.test", "{bcrypt}invented", "An", Role.CUSTOMER);
    }
}
