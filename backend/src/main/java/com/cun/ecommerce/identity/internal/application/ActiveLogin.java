package com.cun.ecommerce.identity.internal.application;

import java.util.UUID;

/**
 * Who sends a request, as the session says. An operation that must not happen after a revocation compares the version again
 * inside its transaction.
 */
public record ActiveLogin(UUID accountId, int securityVersion) {}
