package com.cun.ecommerce.seller.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SlugTests {

    /** The same as in the table. */
    private static final String FORM = "[a-z0-9]+(-[a-z0-9]+)*";

    @ParameterizedTest
    @CsvSource({
        "Tiệm May An, tiem-may-an",
        "TIỆM MAY AN, tiem-may-an",
        "Đồ Gỗ Đà Nẵng, do-go-da-nang",
        "ưu đãi ơ ă â ê ô ỹ ỵ, uu-dai-o-a-a-e-o-y-y",
        "An & Bình: Shop #1!, an-binh-shop-1",
        "' -- An -- ', an",
        "An_Bình/Cường, an-binh-cuong",
        "An \uD83D\uDE00 Bình, an-binh",
        "商店 An, an",
        "2024, 2024",
        "商店商店, ''",
        "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00, ''",
        "'---', ''"
    })
    void slugComesFromTheName(String name, String slug) {
        assertThat(Slug.of(name)).isEqualTo(slug);
        assertThat(Slug.of(Normalizer.normalize(name, Normalizer.Form.NFD))).isEqualTo(slug);
    }

    @Test
    void slugIsCutWithoutAHyphenAtTheEnd() {
        assertThat(Slug.of("a".repeat(61))).isEqualTo("a".repeat(60));
        assertThat(Slug.of("a".repeat(59) + " b")).isEqualTo("a".repeat(59));
        // One character that becomes several must not break the limit.
        assertThat(Slug.of("\u1EBF".repeat(60))).isEqualTo("e".repeat(60));
    }

    @Test
    void endingFitsInTheLimit() {
        assertThat(Slug.withEnding("tiem-may-an", "k7m2qx")).isEqualTo("tiem-may-an-k7m2qx");
        assertThat(Slug.withEnding("", "k7m2qx")).isEqualTo("shop-k7m2qx");
        assertThat(Slug.withEnding("a".repeat(60), "k7m2qx")).hasSize(60).matches(FORM);
        assertThat(Slug.withEnding("a".repeat(52) + "-" + "b".repeat(7), "k7m2qx"))
                .isEqualTo("a".repeat(52) + "-k7m2qx");
    }

    @Test
    void endingsAreRandom() {
        var endings = new HashSet<String>();
        for (int i = 0; i < 1000; i++) {
            endings.add(Slug.randomEnding());
        }

        assertThat(endings).hasSize(1000).allMatch(it -> it.matches("[a-z0-9]{6}"));
        assertThat(String.join("", endings).chars().distinct().count()).isEqualTo(36);
    }
}
