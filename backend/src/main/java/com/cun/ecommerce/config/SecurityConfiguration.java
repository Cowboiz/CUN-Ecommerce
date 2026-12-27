package com.cun.ecommerce.config;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;

/** Denies every request that is not listed here. Rules for roles come with M2-04. */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    static final String HEALTH_PATH = "/api/actuator/health";
    static final String REGISTRATION_PATH = "/api/v1/auth/register";
    static final String LOGIN_PATH = "/api/v1/auth/login";
    static final String LOGOUT_PATH = "/api/v1/auth/logout";
    static final String CURRENT_USER_PATH = "/api/v1/auth/me";

    /** The cookie XSRF-TOKEN, which JavaScript must read. One setting makes both cookies secure, so none can be forgotten. */
    @Bean
    CsrfTokenRepository csrfTokens(@Value("${server.servlet.session.cookie.secure}") boolean secure) {
        var tokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        tokens.setCookieCustomizer(
                cookie -> cookie.secure(secure).sameSite("Lax").path("/"));
        return tokens;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityProblemHandler problems,
            SecurityContextRepository sessions,
            CsrfTokenRepository csrfTokens)
            throws Exception {
        return http.authorizeHttpRequests(requests -> requests
                        // Internal forward that renders an error. Without it, a 400 or 500 would be reported as 401.
                        // A client that asks for /error directly is still denied.
                        .dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, HEALTH_PATH)
                        .permitAll()
                        // Without a login, but not without the CSRF token.
                        .requestMatchers(HttpMethod.POST, REGISTRATION_PATH, LOGIN_PATH)
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, LOGOUT_PATH)
                        .authenticated()
                        // A guest gets 401 and, as with every GET, a CSRF token.
                        .requestMatchers(HttpMethod.GET, CURRENT_USER_PATH)
                        .authenticated()
                        .anyRequest()
                        .denyAll())
                // An API answers with a problem response, not with a redirect to a login page.
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                // Token cookie plus X-XSRF-TOKEN header.
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens))
                // Reads the account behind the session in every request that needs a login.
                .securityContext(context -> context.securityContextRepository(sessions))
                // Would create a session for every denied request, to return to it after a login page.
                .requestCache(AbstractHttpConfigurer::disable)
                // Would add a public /logout that redirects. The real one is a controller of identity.
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }
}
