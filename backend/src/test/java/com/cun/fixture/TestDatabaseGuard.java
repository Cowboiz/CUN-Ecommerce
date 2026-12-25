package com.cun.fixture;

import java.sql.SQLException;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

/**
 * Lets tests use only the temporary database of the current run.
 *
 * <p>Whoever creates the database, {@link TestDatabase} or scripts/test-database.ps1, writes a new random identifier into
 * it, as a comment that only the administrator can change, and passes the same identifier to the tests. The guard compares the two as soon as Spring has created a
 * DataSource or Flyway, before anything can use it. It asks the finished object, so it does not matter which setting
 * chose the address. Without a DataSource or Flyway it does nothing. Registered in META-INF/spring.factories.
 */
public final class TestDatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    public static final String VARIABLE = "CUN_TEST_DATABASE_ID";

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        var environment = context.getEnvironment();
        context.getBeanFactory().addBeanPostProcessor(new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (bean instanceof DataSource dataSource) {
                    verify(environment, dataSource);
                } else if (bean instanceof Flyway flyway) {
                    // Flyway has its own connection, with another role and possibly another address.
                    verify(environment, flyway.getConfiguration().getDataSource());
                }
                return bean;
            }
        });
    }

    private static void verify(Environment environment, DataSource dataSource) {
        var expected = environment.getProperty(VARIABLE);
        if (expected == null) {
            throw refused(VARIABLE + " is missing", null);
        }
        if (!expected.matches("[0-9a-f]{32}")) {
            throw refused(VARIABLE + " is not a valid identifier", null);
        }
        String actual;
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("""
                        SELECT shobj_description(oid, 'pg_database') FROM pg_database
                         WHERE datname = current_database()""")) {
            actual = rows.next() ? rows.getString(1) : null;
        } catch (SQLException error) {
            throw refused("the identity of the database could not be read", error);
        }
        if (!("cun-test:" + expected).equals(actual)) {
            throw refused("this is not the database of the current test run", null);
        }
    }

    private static IllegalStateException refused(String reason, Exception cause) {
        return new IllegalStateException(
                "Database test refused: " + reason
                        + ". Nothing was changed. Run mvnw verify or scripts/test-database.ps1.",
                cause);
    }
}
