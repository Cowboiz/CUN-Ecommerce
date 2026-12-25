package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;

/**
 * Repeats all database tests while spring.datasource.url names the unmarked control database, but a Hikari setting leads
 * the application to the right one. A test that connected to the configured address, instead of the address that
 * TestDatabaseGuard verified, would write to the control database. The inherited check at the end shows that nothing did.
 */
@Tag("database")
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.datasource.url=jdbc:postgresql://${CUN_DB_HOST}:${CUN_DB_PORT}/control",
            "spring.datasource.hikari.jdbc-url=jdbc:postgresql://${CUN_DB_HOST}:${CUN_DB_PORT}/cun"
        })
class OverriddenAddressTests extends DatabaseFoundationTests {

    @Test
    void configuredAddressDiffersFromTheVerifiedOne(@Value("${spring.datasource.url}") String configured)
            throws SQLException {
        assertThat(configured).endsWith("/control");
        try (var app = application.getConnection();
                var migration = flyway.getConfiguration().getDataSource().getConnection()) {
            assertThat(app.getCatalog()).isEqualTo("cun");
            assertThat(migration.getCatalog()).isEqualTo("cun");
        }
    }
}
