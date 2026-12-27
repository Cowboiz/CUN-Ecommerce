package com.cun.ecommerce.identity.internal.application;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Which passwords are accepted (docs/M2_PLAN.md#password-policy). The answers never contain the password or a part of it.
 */
@Component
public class PasswordPolicy {

    public static final int MIN_CHARACTERS = 15;
    /** Bcrypt ignores everything after this many bytes. */
    public static final int MAX_BYTES = 72;

    private static final int LONGEST_REPEATED_PART = 4;
    private static final List<String> KEYBOARD_ROWS = List.of(
            "1234567890",
            "0123456789",
            "qwertyuiop",
            "asdfghjkl",
            "zxcvbnm",
            "qwertyuiopasdfghjklzxcvbnm",
            "1qaz2wsx3edc4rfv5tgb6yhn7ujm8ik9ol0p",
            "abcdefghijklmnopqrstuvwxyz");

    private final Set<String> common = new HashSet<>();

    PasswordPolicy() {
        read("passwords/common.txt");
        read("passwords/cun.txt");
    }

    /**
     * The form that is checked and stored. The same letter can be typed as one or as several characters, depending on the
     * keyboard, and the hash would differ. Call it once, before anything else, wherever a password arrives.
     */
    public static String normalize(String password) {
        return Normalizer.normalize(password, Normalizer.Form.NFC);
    }

    /**
     * Why no account can have this password, as a text for the client, or nothing. Bcrypt would ignore a part of it, so
     * another password would match. Expects the normal form.
     */
    public static Optional<String> whyImpossible(String password) {
        // Half of a character outside the basic plane. UTF-8 cannot express it, so Java would hash a "?" instead.
        if (password.codePoints().anyMatch(character -> Character.getType(character) == Character.SURROGATE)) {
            return Optional.of("contains invalid characters");
        }
        // Without a number: how many letters fit depends on the letters.
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return Optional.of("is too long");
        }
        return Optional.empty();
    }

    /** What is wrong with a new password, as a text for the client, or nothing. Expects both values in their normal form. */
    public Optional<String> problemOf(String password, String email) {
        var impossible = whyImpossible(password);
        if (impossible.isPresent()) {
            return impossible;
        }
        if (password.codePointCount(0, password.length()) < MIN_CHARACTERS) {
            return Optional.of("must have at least " + MIN_CHARACTERS + " characters");
        }
        return isEasyToGuess(password.toLowerCase(Locale.ROOT), email)
                ? Optional.of("is too easy to guess")
                : Optional.empty();
    }

    /** Always the whole password. A part may be common. */
    private boolean isEasyToGuess(String password, String email) {
        return password.equals(email)
                || common.contains(password)
                || repeatsAShortPart(password)
                || KEYBOARD_ROWS.stream().anyMatch(row -> follows(row, password));
    }

    /** Such as "aaaaaaaaaaaaaaa" or "abcabcabcabcabc". */
    private static boolean repeatsAShortPart(String password) {
        var characters = password.codePoints().toArray();
        for (int length = 1; length <= LONGEST_REPEATED_PART; length++) {
            int position = length;
            while (position < characters.length && characters[position] == characters[position - length]) {
                position++;
            }
            if (position == characters.length) {
                return true;
            }
        }
        return false;
    }

    /** In either direction, from any key, and starting again after the last one. */
    private static boolean follows(String row, String password) {
        var endless = row.repeat(MAX_BYTES / row.length() + 2);
        return endless.contains(password) || endless.contains(new StringBuilder(password).reverse());
    }

    private void read(String file) {
        try {
            new ClassPathResource(file)
                    .getContentAsString(StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isEmpty() && !line.equals("#") && !line.startsWith("# "))
                    .forEach(common::add);
        } catch (IOException error) {
            // The application must not start without its list.
            throw new UncheckedIOException(error);
        }
    }
}
