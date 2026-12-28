package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.LoggableException;

/** Its cause is already safe to log: errors of a mail library quote the address of the recipient. */
class EmailNotSentException extends RuntimeException {

    EmailNotSentException(Throwable error) {
        super("The email was not sent", LoggableException.of(error));
    }
}
