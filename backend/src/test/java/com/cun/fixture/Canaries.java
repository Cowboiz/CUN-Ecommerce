package com.cun.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Made-up values that exist nowhere else, each with its kind. A search answers with kinds only, so that the report of a failing
 * test never becomes the leak that it reports.
 */
public final class Canaries {

    /** The forms that tests use: a UUID with or without hyphens, a reset token, a bcrypt hash, an invented mobile number. */
    private static final Pattern VALUES = Pattern.compile(
            "[0-9a-f]{8}-?([0-9a-f]{4}-?){3}[0-9a-f]{12}|(?<=token=)[\\w-]+|\\$2a\\$\\S+|\\b09\\d{8}\\b",
            Pattern.CASE_INSENSITIVE);

    private final Map<String, String> values = new LinkedHashMap<>();

    /** Returns the value, so that it can be used at once. */
    public String add(String kind, String value) {
        // A short or missing value would be found everywhere or nowhere.
        assertThat(value != null && value.length() >= 9)
                .as(kind + " can be searched for")
                .isTrue();
        assertThat(values.put(kind, value) == null).as(kind + " is new").isTrue();
        return value;
    }

    /** Kinds of the values that the text contains, in any letter case, also as the hexadecimal form of their bytes. */
    public List<String> in(String text) {
        var lower = text.toLowerCase(Locale.ROOT);
        return values.entrySet().stream()
                .filter(it -> lower.contains(it.getValue().toLowerCase(Locale.ROOT))
                        || lower.contains(HexFormat.of().formatHex(it.getValue().getBytes(StandardCharsets.UTF_8))))
                .map(Map.Entry::getKey)
                .toList();
    }

    /** For a text that is printed when a test fails. */
    public static String mask(String text) {
        return VALUES.matcher(text).replaceAll("***");
    }
}
