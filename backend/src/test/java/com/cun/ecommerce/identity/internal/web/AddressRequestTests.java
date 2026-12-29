package com.cun.ecommerce.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Normal form and rules of an address, without HTTP. AddressTests sends some of them. */
class AddressRequestTests {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    @ParameterizedTest
    @CsvSource({
        "0912345678, 0912345678",
        "+84912345678, 0912345678",
        "'+84 912 345 678', 0912345678",
        "0912.345.678, 0912345678",
        "'\u00a00912\u00a0345 678 ', 0912345678",
        "0312345678, 0312345678",
        "0512345678, 0512345678",
        "0712345678, 0712345678",
        "0812345678, 0812345678",
        "02838291234, 02838291234",
        "'+84 28 3829 1234', 02838291234"
    })
    void phoneNumbersHaveOneForm(String typed, String stored) {
        var request = withPhone(typed);

        assertThat(VALIDATOR.validate(request)).isEmpty();
        assertThat(request.content().phone()).isEqualTo(stored);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "912345678",
                "84912345678",
                "+840912345678",
                "0412345678",
                "0612345678",
                "091234567",
                "09123456789",
                "0283829123",
                "0912-345-678",
                "0912345678\n",
                "0912345678 x",
                "0+84912345678",
                "+1 912 345 678",
                "\u0660\u0669\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668"
            })
    void otherNumbersAreRefused(String typed) {
        assertThat(VALIDATOR.validate(withPhone(typed)))
                .singleElement()
                .satisfies(it -> assertThat(it.getMessage()).isEqualTo("must be a Vietnamese phone number"));
    }

    static Stream<Arguments> texts() {
        return Stream.of(
                Arguments.of("ế".repeat(100), "ế".repeat(200), 0),
                // One character for a person, two for Java.
                Arguments.of("\uD83D\uDE00".repeat(100), "\uD83D\uDE00".repeat(200), 0),
                Arguments.of("a", "a", 0),
                Arguments.of("ế".repeat(101), "ế".repeat(201), 4),
                Arguments.of("", " \u00a0\t", 4),
                Arguments.of("a\nb", "a\u0000b", 4),
                Arguments.of("\uD83D", "\uDE00", 4),
                Arguments.of(null, null, 4));
    }

    @ParameterizedTest
    @MethodSource
    void texts(String text, String street, int problems) {
        var request = new AddressRequest(text, "0912345678", text, text, street, null);

        assertThat(VALIDATOR.validate(request)).hasSize(problems);
    }

    @Test
    void spacesAtTheEndsDisappearAndNothingElse() {
        var content = new AddressRequest(
                        " Nguyễn  Văn An\u2003", "0912345678", "\u3000Hà Nội", "Xã A\t", "\n1/2 Lê Lợi ", true)
                .content();

        assertThat(content.recipient()).isEqualTo("Nguyễn  Văn An");
        assertThat(content.province()).isEqualTo("Hà Nội");
        assertThat(content.ward()).isEqualTo("Xã A");
        assertThat(content.street()).isEqualTo("1/2 Lê Lợi");
        assertThat(content.isDefault()).isTrue();
        assertThat(withPhone("0912345678").content().isDefault()).isFalse();
    }

    @Test
    void nothingPrintsWhereSomebodyLives() {
        var request = new AddressRequest("Secret", "0912345678", "Secret", "Secret", "Secret", true);

        assertThat(request + " " + request.content()).isEqualTo("AddressRequest[] Content[]");
        assertThat(new PasswordChangeRequest("Secret", "Secret")).hasToString("PasswordChangeRequest[]");
        assertThat(new ProfileRequest("Secret")).hasToString("ProfileRequest[]");
    }

    private static AddressRequest withPhone(String phone) {
        return new AddressRequest("An", phone, "A", "B", "C", null);
    }
}
