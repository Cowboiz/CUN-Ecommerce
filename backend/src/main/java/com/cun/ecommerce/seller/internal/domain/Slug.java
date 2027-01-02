package com.cun.ecommerce.seller.internal.domain;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Locale;

/** The name of a shop in an address, such as tiem-may-an. Only from the name of the shop, which is public, and chance. */
public final class Slug {

    /** With the ending. */
    public static final int MAX_LENGTH = 60;

    private static final int ENDING_LENGTH = 6;
    private static final String CHARACTERS = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Slug() {}

    /** Empty if the name has no letter from a to z and no digit, also not with a mark. */
    public static String of(String name) {
        var letters = Normalizer.normalize(name.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                // Not a d with a mark, but a letter of its own.
                .replace('đ', 'd');
        return cut(letters.replaceAll("[^a-z0-9]+", "-").replaceFirst("^-", ""), MAX_LENGTH);
    }

    /** When the plain one is taken or empty. */
    public static String withEnding(String slug, String ending) {
        return (slug.isEmpty() ? "shop" : cut(slug, MAX_LENGTH - 1 - ending.length())) + "-" + ending;
    }

    /** One of more than two billion. */
    public static String randomEnding() {
        var ending = new StringBuilder();
        for (int i = 0; i < ENDING_LENGTH; i++) {
            ending.append(CHARACTERS.charAt(RANDOM.nextInt(CHARACTERS.length())));
        }
        return ending.toString();
    }

    private static String cut(String slug, int length) {
        return slug.substring(0, Math.min(slug.length(), length)).replaceFirst("-$", "");
    }
}
