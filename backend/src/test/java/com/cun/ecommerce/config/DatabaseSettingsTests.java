package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ConnectionCounter;
import com.cun.fixture.TestDatabaseGuard;
import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Uses only invented variables and a counter in place of the database. */
class DatabaseSettingsTests {

    private ConnectionCounter database;

    @BeforeEach
    void listen() throws IOException {
        database = new ConnectionCounter();
    }

    @AfterEach
    void close() throws IOException {
        database.close();
    }

    @ParameterizedTest
    @CsvSource({"CUN_DB_APP_PASSWORD, CUN_DB_MIGRATION_PASSWORD", "CUN_DB_MIGRATION_PASSWORD, CUN_DB_APP_PASSWORD"})
    void missingPasswordStopsTheStartBeforeAnyConnection(String missing, String present) {
        assertThat(database.startupErrorWith(Map.of(present, "invented")))
                .hasStackTraceContaining("Could not resolve placeholder '" + missing + "'");
        assertThat(database.connections()).isZero();
    }

    @Test
    void otherVariablesDoNotReplaceAMissingPassword() {
        var others = Map.of(
                "CUN_DB_ADMIN_PASSWORD", "invented",
                "CUN_DB_PASSWORD", "invented",
                "PGPASSWORD", "invented");

        assertThat(database.startupErrorWith(others))
                .hasStackTraceContaining("Could not resolve placeholder 'CUN_DB_APP_PASSWORD'");
        assertThat(database.connections()).isZero();
    }

    /** Shows that the tests above would notice a connection. */
    @Test
    void completeSettingsReachTheConfiguredAddress() {
        database.startupErrorWith(Map.of(
                "CUN_DB_APP_PASSWORD",
                "invented",
                "CUN_DB_MIGRATION_PASSWORD",
                "invented",
                TestDatabaseGuard.VARIABLE,
                "0".repeat(32)));

        assertThat(database.connections()).isPositive();
    }
}
