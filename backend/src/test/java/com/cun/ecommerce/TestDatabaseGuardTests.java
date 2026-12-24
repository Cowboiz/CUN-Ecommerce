package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ConnectionCounter;
import com.cun.fixture.TestDatabaseGuard;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Part of every build, so a guard that is no longer registered is noticed without a database. */
class TestDatabaseGuardTests {

    private static final Map<String, String> ORDINARY_SETTINGS =
            Map.of("CUN_DB_APP_PASSWORD", "invented", "CUN_DB_MIGRATION_PASSWORD", "invented");

    @Test
    void ordinarySettingsAreRefusedWithoutAConnection() throws IOException {
        try (var database = new ConnectionCounter()) {
            assertThat(database.startupErrorWith(ORDINARY_SETTINGS))
                    .hasStackTraceContaining("Database test refused: CUN_TEST_DATABASE_ID is missing");
            assertThat(database.connections()).isZero();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "true", "cun", "0123456789abcdef", "0000000000000000000000000000000G"})
    void invalidIdentifierIsRefusedWithoutAConnection(String identifier) throws IOException {
        try (var database = new ConnectionCounter()) {
            assertThat(database.startupErrorWith(with(identifier)))
                    .hasStackTraceContaining("Database test refused: CUN_TEST_DATABASE_ID is not a valid identifier");
            assertThat(database.connections()).isZero();
        }
    }

    @Test
    void databaseThatCannotBeIdentifiedIsRefused() throws IOException {
        try (var database = new ConnectionCounter()) {
            assertThat(database.startupErrorWith(with("0".repeat(32))))
                    .hasStackTraceContaining("Database test refused: the identity of the database could not be read");
            assertThat(database.connections()).isPositive();
        }
    }

    private static Map<String, String> with(String identifier) {
        var settings = new HashMap<>(ORDINARY_SETTINGS);
        settings.put(TestDatabaseGuard.VARIABLE, identifier);
        return settings;
    }
}
