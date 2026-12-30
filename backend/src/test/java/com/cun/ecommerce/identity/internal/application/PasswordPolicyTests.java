package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

class PasswordPolicyTests {

    private static final String EMAIL = "an.nguyen@example.test";
    private static final String TOO_SHORT = "must have at least 15 characters";
    private static final String TOO_LONG = "is too long";
    private static final String TOO_EASY = "is too easy to guess";

    private final PasswordPolicy policy = new PasswordPolicy();

    @Test
    void charactersAreCountedAsCodePoints() {
        assertThat(problem("violet-kettle1")).isEqualTo(TOO_SHORT); // 14
        assertThat(problem("violet-kettle12")).isNull(); // 15
        // 14 and 15 letters, but 42 and 45 bytes.
        assertThat(problem("ếộữằẩỗửựặẵễỡợị")).isEqualTo(TOO_SHORT);
        assertThat(problem("ếộữằẩỗửựặẵễỡợịọ")).isNull();
        // 14 emoji are 28 values of the type char.
        assertThat(problem("😀🐶🌊🍜🚲🎈🌵🔑📚🎻🧊🪁🦆🍋")).isEqualTo(TOO_SHORT);
        assertThat(problem("😀🐶🌊🍜🚲🎈🌵🔑📚🎻🧊🪁🦆🍋🛶")).isNull();
    }

    @Test
    void lengthIsLimitedInBytes() {
        var letters = "violet-kettle-on-a-boat-with-nine-quiet-geese-and-one-loud-duck-at-dusk!";
        assertThat(letters).hasSize(72);
        assertThat(problem(letters)).isNull();
        assertThat(problem(letters + "!")).isEqualTo(TOO_LONG);
        // 24 letters with three bytes each fit exactly. One more letter, or one more byte, does not.
        var vietnamese = "ếộữằẩỗửựặẵễỡợịọẻẽẹủũỉĩỳỷ";
        vietnamese = vietnamese.replace("ũ", "ứ").replace("ĩ", "ừ");
        assertThat(vietnamese.getBytes(StandardCharsets.UTF_8)).hasSize(72);
        assertThat(problem(vietnamese)).isNull();
        assertThat(problem(vietnamese + "a")).isEqualTo(TOO_LONG);
    }

    /** The same password from two keyboards, one of which sends the accents as separate characters. */
    @Test
    void bothWaysToWriteAnAccentAreTheSamePassword() {
        var composed = "tiếng-việt-đẹp-lắm";
        var decomposed = java.text.Normalizer.normalize(composed, java.text.Normalizer.Form.NFD);
        assertThat(decomposed).isNotEqualTo(composed);

        assertThat(PasswordPolicy.normalize(decomposed)).isEqualTo(composed);
        // 14 letters stay 14, although they arrive as more than 15 characters.
        assertThat(problem("ế".repeat(7) + "ộ".repeat(7))).isEqualTo(TOO_SHORT);
        assertThat(problem("e\u0302\u0301".repeat(7) + "o\u0323\u0302".repeat(7)))
                .isEqualTo(TOO_SHORT);
    }

    @Test
    void spacesCountAndStay() {
        assertThat(PasswordPolicy.normalize("  violet kettle ")).isEqualTo("  violet kettle ");
        assertThat(problem("violet kettle  ")).isNull();
        assertThat(problem("violet kettle ")).isEqualTo(TOO_SHORT);
    }

    /** Java would hash "?" for each of them, so different passwords would be the same. */
    @ParameterizedTest
    @ValueSource(strings = {"violet-kettle-\uD83D", "\uDE00-violet-kettle", "violet\uDE00\uD83D-kettle"})
    void halfCharactersAreRefused(String password) {
        assertThat(problem(password)).isEqualTo("contains invalid characters");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "123123123123123", // SecLists
                "PolniyPizdec110211",
                "CunEcommerce2026", // our own list
                "mật khẩu của tôi",
                "aaaaaaaaaaaaaaaa",
                "AbcAbcAbcAbcAbcA",
                "😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀",
                "qwertyuiopqwertyuiop",
                "1234567890123456",
                "LKJHGFDSALKJHGFDSA",
                "defghijklmnopqrstu",
                "An.Nguyen@example.test"
            })
    void easyPasswordsAreRefused(String password) {
        assertThat(problem(password)).isEqualTo(TOO_EASY);
    }

    /** frontend/src/shared/lib/newPassword.test.ts reads the same file, so the form and the backend cannot drift apart. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("sharedWithTheFrontend")
    void sharedCasesHaveTheSameResult(String name, String password, String expected) {
        assertThat(problem(password)).isEqualTo(expected);
    }

    static Stream<Arguments> sharedWithTheFrontend() throws IOException {
        var texts = Map.of("short", TOO_SHORT, "long", TOO_LONG, "malformed", "contains invalid characters");
        var file = new ClassPathResource("password-vectors.json");
        return JsonMapper.shared().readTree(file.getInputStream()).valueStream().map(entry -> {
            var problem = entry.get("problem");
            return Arguments.of(
                    entry.get("name").asString(),
                    entry.get("password").asString(),
                    problem.isNull() ? null : texts.get(problem.asString()));
        });
    }

    /** Only the whole password is compared. No kind of character is demanded. */
    @ParameterizedTest
    @ValueSource(
            strings = {"123123123123123 but longer", "violetkettleboat", "749201836592716", "cun is where I buy tea"})
    void commonPartsAndSimpleLettersAreAllowed(String password) {
        assertThat(problem(password)).isNull();
    }

    /** An entry that breaks another rule, or is not in the compared form, would never match anything. */
    @ParameterizedTest
    @ValueSource(strings = {"passwords/common.txt", "passwords/cun.txt"})
    void everyEntryOfTheListsHasAnEffect(String file) throws IOException {
        var entries = new ClassPathResource(file)
                .getContentAsString(StandardCharsets.UTF_8)
                .lines()
                .filter(line -> !line.startsWith("#"))
                .toList();

        assertThat(entries).hasSizeGreaterThan(30).doesNotHaveDuplicates().allSatisfy(entry -> {
            assertThat(entry).isEqualTo(PasswordPolicy.normalize(entry).toLowerCase(Locale.ROOT));
            assertThat(problem(entry)).isEqualTo(TOO_EASY);
        });
    }

    private String problem(String password) {
        return policy.problemOf(PasswordPolicy.normalize(password), EMAIL).orElse(null);
    }
}
