package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApplicationStart;
import com.cun.fixture.TestDatabase;
import com.cun.fixture.TestDatabaseGuard;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tries to reach a second, unmarked database (control-database.sql), whose rights are too wide.
 */
@Tag("database")
class TestDatabaseIdentityTests {

    private static final String OTHER_DATABASE =
            "Database test refused: this is not the database of the current test run";

    private final Map<String, String> settings = new HashMap<>();
    private String control;

    @BeforeEach
    void copyTheSettingsOfThisRun() {
        settings.putAll(TestDatabase.settings());
        // Only the names: a failure must not print the passwords.
        assertThat(settings.keySet()).as("settings of this run").hasSize(5);
        control = "jdbc:postgresql://" + settings.get("CUN_DB_HOST") + ":" + settings.get("CUN_DB_PORT") + "/control";
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    /** As inherited from a shell. The identifier is right, but one of the connections leads to another database. */
    @ParameterizedTest
    @ValueSource(strings = {"SPRING_DATASOURCE_URL", "SPRING_DATASOURCE_HIKARI_JDBC_URL", "SPRING_FLYWAY_URL"})
    void addressFromTheShellIsRefused(String variable) {
        settings.put(variable, control);

        assertThat(ApplicationStart.errorWith(settings)).hasStackTraceContaining(OTHER_DATABASE);
    }

    /** Flyway alone would pass here, so this needs the check of the application connection. */
    @Test
    void applicationAddressIsRefusedEvenWhenFlywayIsRight() {
        settings.put("SPRING_FLYWAY_URL", control.replaceFirst("/control$", "/cun"));
        settings.put("SPRING_DATASOURCE_URL", control);

        assertThat(ApplicationStart.errorWith(settings)).hasStackTraceContaining(OTHER_DATABASE);
    }

    @Test
    void identifierOfAnotherRunIsRefused() {
        settings.put(TestDatabaseGuard.VARIABLE, "0".repeat(32));

        assertThat(ApplicationStart.errorWith(settings)).hasStackTraceContaining(OTHER_DATABASE);
    }

    @Test
    void missingIdentifierIsRefused() {
        settings.remove(TestDatabaseGuard.VARIABLE);
        settings.put("SPRING_DATASOURCE_URL", control);

        assertThat(ApplicationStart.errorWith(settings))
                .hasStackTraceContaining("Database test refused: CUN_TEST_DATABASE_ID is missing");
    }
}
