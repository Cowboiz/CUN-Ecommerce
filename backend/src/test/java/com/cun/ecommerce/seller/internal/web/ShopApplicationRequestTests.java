package com.cun.ecommerce.seller.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.seller.internal.domain.Shop;
import com.cun.ecommerce.seller.internal.domain.ShopStatus;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Normal form and limits of an application, without HTTP. ShopTests sends the limits to a real PostgreSQL. */
class ShopApplicationRequestTests {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();
    private static final String EMOJI = "\uD83D\uDE00";

    static Stream<Arguments> names() {
        return Stream.of(
                Arguments.of(null, false),
                Arguments.of("", false),
                Arguments.of("ab", false),
                Arguments.of("abc", true),
                Arguments.of("a".repeat(60), true),
                Arguments.of("a".repeat(61), false),
                Arguments.of(EMOJI.repeat(2), false),
                Arguments.of(EMOJI.repeat(3), true),
                Arguments.of(EMOJI.repeat(60), true),
                Arguments.of(EMOJI.repeat(61), false),
                // Counted after NFC and without the spaces at the ends.
                Arguments.of("e\u0302\u0301".repeat(2), false),
                Arguments.of("e\u0302\u0301".repeat(60), true),
                Arguments.of("\u3000ab\u00a0", false),
                Arguments.of(" " + "a".repeat(60) + " ", true));
    }

    @ParameterizedTest
    @MethodSource
    void names(String name, boolean valid) {
        assertThat(VALIDATOR.validate(new ShopApplicationRequest(name, "")).isEmpty())
                .isEqualTo(valid);
    }

    static Stream<Arguments> descriptions() {
        return Stream.of(
                Arguments.of(null, false),
                Arguments.of("", true),
                Arguments.of("ế".repeat(1000), true),
                Arguments.of("ế".repeat(1001), false),
                Arguments.of(EMOJI.repeat(1000), true),
                Arguments.of(EMOJI.repeat(1001), false),
                Arguments.of("a\n\nb", true));
    }

    @ParameterizedTest
    @MethodSource
    void descriptions(String description, boolean valid) {
        assertThat(VALIDATOR
                        .validate(new ShopApplicationRequest("abc", description))
                        .isEmpty())
                .isEqualTo(valid);
    }

    /** Also the first and the last character of each refused range, and half an emoji. */
    @ParameterizedTest
    @ValueSource(chars = {0, 1, '\t', 0x0B, '\r', 0x1F, 0x7F, 0x85, 0x9F, 0xD83D, 0xDE00})
    void controlCharactersAreRefused(char character) {
        var text = "ab" + character + "cd";

        assertThat(VALIDATOR.validate(new ShopApplicationRequest(text, text))).hasSize(2);
    }

    @Test
    void lineBreakIsOnlyForTheDescription() {
        assertThat(VALIDATOR.validate(new ShopApplicationRequest("ab\ncd", "ab\ncd")))
                .singleElement()
                .satisfies(it -> assertThat(it.getPropertyPath()).hasToString("name"));
    }

    @Test
    void textGetsItsNormalForm() {
        var request = new ShopApplicationRequest(" Tie\u0323\u0302m  May\u00a0", "\n one\n two \n");

        assertThat(request.name()).isEqualTo("Tiệm  May");
        assertThat(request.description()).isEqualTo("one\n two");
    }

    @Test
    void nothingPrintsWhatSomebodyTyped() {
        var id = UUID.randomUUID();
        var shop = new Shop(
                id, "secret", "Secret", "Secret", ShopStatus.REJECTED, "Secret", "Secret", null, "Secret", 1, 0);

        assertThat(new ShopApplicationRequest("Secret", "Secret") + " " + OwnShopResponse.of(shop) + " " + shop)
                .isEqualTo("ShopApplicationRequest[] OwnShopResponse[] Shop[" + id + "]");
    }
}
