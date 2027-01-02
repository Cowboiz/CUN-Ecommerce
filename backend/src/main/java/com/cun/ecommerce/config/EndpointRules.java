package com.cun.ecommerce.config;

import com.cun.ecommerce.config.EndpointRule.Access;
import java.util.List;
import org.springframework.http.HttpMethod;

/**
 * Every endpoint that somebody may call, one line each. All others are denied, also for an ADMIN. EndpointRulesTests fails for a
 * controller method without a line, and for a line without a controller method.
 */
final class EndpointRules {

    static final List<EndpointRule> ALL = List.of(
            new EndpointRule(HttpMethod.GET, "/api/actuator/health", Access.PUBLIC),
            // Without a login, but not without the CSRF token.
            new EndpointRule(HttpMethod.POST, "/api/v1/auth/register", Access.PUBLIC),
            new EndpointRule(HttpMethod.POST, "/api/v1/auth/login", Access.PUBLIC),
            new EndpointRule(HttpMethod.POST, "/api/v1/auth/password-reset-requests", Access.PUBLIC),
            // The token from the email is the proof.
            new EndpointRule(HttpMethod.POST, "/api/v1/auth/password-resets", Access.PUBLIC),
            new EndpointRule(HttpMethod.POST, "/api/v1/auth/logout", Access.LOGIN),
            // A guest gets 401 and, as with every GET, a CSRF token.
            new EndpointRule(HttpMethod.GET, "/api/v1/auth/me", Access.LOGIN),
            // Any role. "me" is the account of the session, and every query for an address names its owner.
            new EndpointRule(HttpMethod.PATCH, "/api/v1/me", Access.LOGIN),
            new EndpointRule(HttpMethod.PUT, "/api/v1/me/password", Access.LOGIN),
            new EndpointRule(HttpMethod.GET, "/api/v1/me/addresses", Access.LOGIN),
            new EndpointRule(HttpMethod.POST, "/api/v1/me/addresses", Access.LOGIN),
            new EndpointRule(HttpMethod.PUT, "/api/v1/me/addresses/{id}", Access.LOGIN),
            new EndpointRule(HttpMethod.DELETE, "/api/v1/me/addresses/{id}", Access.LOGIN),
            new EndpointRule(HttpMethod.POST, "/api/v1/shop-applications", Access.CUSTOMER),
            // Not SELLER: also for somebody who waits, was rejected, or has not logged in again since the approval.
            new EndpointRule(HttpMethod.GET, "/api/v1/seller/shop", Access.LOGIN));

    private EndpointRules() {}
}
