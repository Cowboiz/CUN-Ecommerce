package com.cun.ecommerce.identity.internal.application;

/** The new password breaks a rule of {@link PasswordPolicy}. Nothing was changed. */
public class UnacceptablePasswordException extends RuntimeException {

    private final String reason;

    UnacceptablePasswordException(String reason) {
        this.reason = reason;
    }

    /** A text for the client, without the password. */
    public String reason() {
        return reason;
    }
}
