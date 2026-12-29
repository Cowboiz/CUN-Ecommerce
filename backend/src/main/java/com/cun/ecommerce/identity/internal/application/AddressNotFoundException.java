package com.cun.ecommerce.identity.internal.application;

/** There is no such address, or it belongs to somebody else. The difference stays in the server: not even the log says it. */
public class AddressNotFoundException extends RuntimeException {}
