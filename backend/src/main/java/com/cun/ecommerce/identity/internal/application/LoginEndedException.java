package com.cun.ecommerce.identity.internal.application;

import org.springframework.security.core.AuthenticationException;

/**
 * The login was good at the start of the request and is no longer: the password was changed or reset, or the account locked. Of
 * this type, so that Spring Security answers 401 when a controller of another module lets it pass.
 */
public class LoginEndedException extends AuthenticationException {

    public LoginEndedException() {
        super("The login has ended");
    }
}
