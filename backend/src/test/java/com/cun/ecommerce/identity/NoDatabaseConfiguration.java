package com.cun.ecommerce.identity;

import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import org.mockito.Mockito;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** For the profile "nodb": the beans exist, as in the application, but behave as if the database were unreachable. */
@Configuration(proxyBeanMethods = false)
@Profile("nodb")
class NoDatabaseConfiguration {

    @Bean
    JdbcClient withoutDatabase() {
        return JdbcClient.create(new DriverManagerDataSource());
    }

    @Bean
    UserAccountRepository withoutAccounts() {
        return Mockito.mock(UserAccountRepository.class);
    }
}
