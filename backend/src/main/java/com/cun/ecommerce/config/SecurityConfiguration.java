package com.cun.ecommerce.config;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.HttpStatusAccessDeniedHandler;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/** Denies every request that is not listed here. Login and roles are added in M2. */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    static final String HEALTH_PATH = "/api/actuator/health";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(requests -> requests
                        // Internal forward that renders an error. Without it, a 400 or 500 would be reported as 401.
                        // A client that asks for /error directly is still denied.
                        .dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, HEALTH_PATH)
                        .permitAll()
                        .anyRequest()
                        .denyAll())
                // An API answers with a status, not with a redirect to a login page.
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                                .accessDeniedHandler(new HttpStatusAccessDeniedHandler(HttpStatus.FORBIDDEN)))
                // Token cookie plus X-XSRF-TOKEN header, for the session login of M2.
                .csrf(CsrfConfigurer::spa)
                // Would create a session for every denied request, to return to it after a login page.
                .requestCache(AbstractHttpConfigurer::disable)
                // Would add a public /logout that redirects. M2 defines the real one.
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }
}
