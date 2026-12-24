package com.cun.ecommerce.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
class DatabaseConfiguration {

    /**
     * Stops the start with the name of a missing variable. Without this check Spring Boot would use the text
     * "${CUN_DB_APP_PASSWORD}" itself as the password, and only report that the login failed.
     */
    @Bean
    static BeanFactoryPostProcessor requiredDatabaseSettings(Environment environment) {
        return beanFactory -> {
            environment.getRequiredProperty("spring.datasource.password");
            environment.getRequiredProperty("spring.flyway.password");
        };
    }
}
