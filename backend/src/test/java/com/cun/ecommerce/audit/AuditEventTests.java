package com.cun.ecommerce.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class AuditEventTests {

    /**
     * A text, a map or an object could carry an email address, a token or a whole request into a table where nothing is ever
     * deleted. If an event needs a text one day, such as the reason of a decision, that is a decision about privacy: change
     * docs/SECURITY.md and this test together.
     */
    @Test
    void entriesCanHoldOnlyIdsAndFixedNames() {
        var values = Stream.of(AuditEvent.class, AuditActor.class)
                .flatMap(type -> Arrays.stream(type.getPermittedSubclasses()))
                .flatMap(type -> Arrays.stream(type.getRecordComponents()))
                .toList();

        assertThat(values).hasSize(5).extracting(RecordComponent::getType).allMatch(AuditEventTests::isHarmless);
        assertThat(isHarmless(String.class)).isFalse();
        assertThat(isHarmless(Object.class)).isFalse();
    }

    @Test
    void accountWithoutIdIsNoActor() {
        assertThatThrownBy(() -> new AuditActor.Account(null)).isInstanceOf(NullPointerException.class);
    }

    private static boolean isHarmless(Class<?> type) {
        return type == UUID.class || type.isEnum();
    }
}
