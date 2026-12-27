package com.cun.ecommerce.identity.internal.application;

/** The password was correct, but the account is locked. Never thrown before the password is checked. */
public class AccountLockedException extends RuntimeException {}
