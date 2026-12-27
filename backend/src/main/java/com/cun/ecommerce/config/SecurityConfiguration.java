package com.cun.ecommerce.config;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.web.SecurityFilterChain;

/** Denies every request that is not listed here. Login and roles are added in M2. */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    static final String HEALTH_PATH = "/api/actuator/health";
    static final String REGISTRATION_PATH = "/api/v1/auth/register";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityProblemHandler problems) throws Exception {
        return http.authorizeHttpRequests(requests -> requests
                        // Internal forward that renders an error. Without it, a 400 or 500 would be reported as 401.
                        // A client that asks for /error directly is still denied.
                        .dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, HEALTH_PATH)
                        .permitAll()
                        // Without a login, but not without the CSRF token.
                        .requestMatchers(HttpMethod.POST, REGISTRATION_PATH)
                        .permitAll()
                        .anyRequest()
                        .denyAll())
                // An API answers with a problem response, not with a redirect to a login page.
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                // Token cookie plus X-XSRF-TOKEN header, for the session login of M2.
                .csrf(CsrfConfigurer::spa)
                // Would create a session for every denied request, to return to it after a login page.
                .requestCache(AbstractHttpConfigurer::disable)
                // Would add a public /logout that redirects. M2 defines the real one.
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }
}
