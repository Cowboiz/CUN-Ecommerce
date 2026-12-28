package com.cun.ecommerce.config;

import com.cun.ecommerce.common.Role;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.SingleResultAuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.util.pattern.PathPatternParser;

/** Denies every request that is not listed in {@link EndpointRules}. */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityProblemHandler problems,
            SecurityContextRepository sessions,
            CsrfTokenRepository csrfTokens)
            throws Exception {
        return build(http, EndpointRules.ALL, problems, sessions, csrfTokens);
    }

    /** Every kind of handler mapping picks up a bean of this type, also the one of Actuator. */
    @Bean
    static MappedInterceptor endpointCheck() {
        return new MappedInterceptor(new String[] {"/**"}, new EndpointCheck());
    }

    /** Tests also use this for endpoints of their own, so that they check the real chain and not a copy. */
    static SecurityFilterChain build(
            HttpSecurity http,
            List<EndpointRule> rules,
            SecurityProblemHandler problems,
            SecurityContextRepository sessions,
            CsrfTokenRepository csrfTokens)
            throws Exception {
        return http.authorizeHttpRequests(requests -> {
                    // Internal forward that renders an error. Without it, a 400 or 500 would be reported as 401.
                    // A client that asks for /error directly is still denied.
                    requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    // The first match decides. Spring MVC prefers /shops/mine to /shops/{id}, so the rules must do the
                    // same. If they ever disagree, EndpointCheck refuses the request.
                    rules.stream()
                            .sorted(Comparator.comparing(rule -> PathPatternParser.defaultInstance.parse(rule.path())))
                            .forEach(rule -> requests.requestMatchers(rule.method(), rule.path())
                                    .access(access(rule)));
                    requests.anyRequest().denyAll();
                })
                // An API answers with a problem response, not with a redirect to a login page.
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens).csrfTokenRequestHandler(new HeaderOnly()))
                // Reads the account behind the session in every request that needs a login.
                .securityContext(context -> context.securityContextRepository(sessions))
                // Would create a session for every denied request, to return to it after a login page.
                .requestCache(AbstractHttpConfigurer::disable)
                // Would add a public /logout that redirects. The real one is a controller of identity.
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }

    private static AuthorizationManager<RequestAuthorizationContext> access(EndpointRule rule) {
        AuthorizationManager<RequestAuthorizationContext> access = switch (rule.access()) {
            case PUBLIC -> SingleResultAuthorizationManager.permitAll();
            case LOGIN -> AuthenticatedAuthorizationManager.authenticated();
            case CUSTOMER -> AuthorityAuthorizationManager.hasRole(Role.CUSTOMER.name());
            case SELLER -> AuthorityAuthorizationManager.hasRole(Role.SELLER.name());
            case ADMIN -> AuthorityAuthorizationManager.hasRole(Role.ADMIN.name());
        };
        return (user, context) -> {
            context.getRequest().setAttribute(EndpointCheck.PATH, rule.path());
            return access.authorize(user, context);
        };
    }

    /** Spring would also accept a parameter of a form or of the address, and addresses end up in logs. */
    private static class HeaderOnly implements CsrfTokenRequestHandler {

        /** Asks for the token at once, so a guest gets the cookie with the first GET request. */
        @Override
        public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> token) {
            token.get();
        }

        @Override
        public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
            return request.getHeader(token.getHeaderName());
        }
    }
}
