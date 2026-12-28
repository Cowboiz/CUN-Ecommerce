package com.cun.ecommerce.identity.internal.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

/** The secret in a reset link. Whoever has it can change the password, so it exists only in memory and in the email. */
record ResetToken(String value) {

    private static final int BYTES = 32;
    private static final Pattern FORM = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    static ResetToken random() {
        var bytes = new byte[BYTES];
        RANDOM.nextBytes(bytes);
        return new ResetToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    /** Empty for a text that cannot be a token. */
    static Optional<ResetToken> of(String text) {
        return FORM.matcher(text).matches() ? Optional.of(new ResetToken(text)) : Optional.empty();
    }

    /** What the database stores. */
    byte[] hash() {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    /** A record would print the token. */
    @Override
    public String toString() {
        return "ResetToken[]";
    }
}
