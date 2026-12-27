package com.cun.ecommerce.identity.internal.application;

/** The normal form of an address, in which it is stored, searched and counted. */
public final class EmailAddress {

    /** Printable ASCII with exactly one @. Whether the address exists, only an email could show. */
    public static final String PATTERN = "^[!-?A-~]+@[!-?A-~]+$";

    private EmailAddress() {}

    /**
     * Without spaces at the ends and in lower case, but only A to Z. toLowerCase() also turns the Kelvin sign into "k", and
     * another address would pass as this one.
     */
    public static String normalize(String address) {
        var result = new StringBuilder(address.strip());
        for (int i = 0; i < result.length(); i++) {
            char letter = result.charAt(i);
            if (letter >= 'A' && letter <= 'Z') {
                result.setCharAt(i, (char) (letter + ('a' - 'A')));
            }
        }
        return result.toString();
    }
}
