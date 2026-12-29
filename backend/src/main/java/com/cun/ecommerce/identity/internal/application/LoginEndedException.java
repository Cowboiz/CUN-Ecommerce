package com.cun.ecommerce.identity.internal.application;

/** The login was good at the start of the request and is no longer: the password was changed or reset, or the account locked. */
public class LoginEndedException extends RuntimeException {}
