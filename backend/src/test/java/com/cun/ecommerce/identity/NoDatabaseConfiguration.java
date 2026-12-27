package com.cun.ecommerce.identity;

import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.session.MapSession;
import org.springframework.session.MapSessionRepository;
import org.springframework.session.SessionRepository;

/** For the profile "nodb": the beans exist, as in the application, but behave as if the database were unreachable. */
@Configuration(proxyBeanMethods = false)
@Profile("nodb")
class NoDatabaseConfiguration {

    @Bean
    JdbcClient withoutDatabase() {
        return JdbcClient.create(new DriverManagerDataSource());
    }

    @Bean
    SessionRepository<MapSession> withoutSessions() {
        return new MapSessionRepository(new HashMap<>());
    }

    @Bean
    UserAccountRepository withoutAccounts() {
        // Not Mockito: it prints a line of its own, and JsonLogTests reads everything that the program prints.
        return (UserAccountRepository) Proxy.newProxyInstance(
                UserAccountRepository.class.getClassLoader(),
                new Class<?>[] {UserAccountRepository.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "toString" -> "no accounts";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == arguments[0];
                    default -> throw new DataAccessResourceFailureException("No database");
                });
    }
}
