package com.cun.ecommerce.identity.internal.web;

/** One line of text that somebody typed, such as a name. */
final class PlainText {

    /** Java and PostgreSQL both count code points here. A half surrogate cannot be stored. */
    static final String UP_TO_100 = "^[^\\p{Cc}\\p{Cs}]{1,100}$";

    static final String UP_TO_100_MESSAGE = "must have 1 to 100 characters and no control characters";

    static final String UP_TO_200 = "^[^\\p{Cc}\\p{Cs}]{1,200}$";
    static final String UP_TO_200_MESSAGE = "must have 1 to 200 characters and no control characters";

    private PlainText() {}

    /** Null stays null. strip() leaves some spaces of Unicode. No regular expression: it would need very long for many spaces in the middle. */
    static String withoutSpacesAtTheEnds(String text) {
        if (text == null) {
            return null;
        }
        int start = 0;
        int end = text.length();
        while (start < end && isSpace(text.charAt(start))) {
            start++;
        }
        while (end > start && isSpace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean isSpace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character);
    }
}
