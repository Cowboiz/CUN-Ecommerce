package com.cun.ecommerce.identity.internal.web;

import org.springframework.boot.session.autoconfigure.DefaultCookieSerializerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class SessionConfiguration {

    /**
     * The ID is plain text already. Decoding base64 could produce any character from a cookie that somebody made up, also one
     * that PostgreSQL refuses, and a wrong cookie would be an error of the server instead of a guest.
     */
    @Bean
    DefaultCookieSerializerCustomizer plainSessionId() {
        return cookie -> cookie.setUseBase64Encoding(false);
    }
}
