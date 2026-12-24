package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.cun.ecommerce.CunApplication;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/**
 * Starts the application with invented environment variables only, so the variables of the developer have no influence.
 * The database address is a socket of this test that counts connections, so no real database can be reached.
 */
class DatabaseSettingsTests {

    private final AtomicInteger connections = new AtomicInteger();
    private ServerSocket database;

    @BeforeEach
    void listen() throws IOException {
        database = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            while (!database.isClosed()) {
                try (var connection = database.accept()) {
                    connections.incrementAndGet();
                } catch (IOException closed) {
                    // The test has ended.
                }
            }
        });
    }

    @AfterEach
    void close() throws IOException {
        database.close();
    }

    @ParameterizedTest
    @CsvSource({"CUN_DB_APP_PASSWORD, CUN_DB_MIGRATION_PASSWORD", "CUN_DB_MIGRATION_PASSWORD, CUN_DB_APP_PASSWORD"})
    void missingPasswordStopsTheStartBeforeAnyConnection(String missing, String present) {
        assertThat(startupError(Map.of(present, "invented")))
                .hasStackTraceContaining("Could not resolve placeholder '" + missing + "'");
        assertThat(connections).hasValue(0);
    }

    @Test
    void otherVariablesDoNotReplaceAMissingPassword() {
        var others = Map.of(
                "CUN_DB_ADMIN_PASSWORD", "invented",
                "CUN_DB_PASSWORD", "invented",
                "PGPASSWORD", "invented");

        assertThat(startupError(others)).hasStackTraceContaining("Could not resolve placeholder 'CUN_DB_APP_PASSWORD'");
        assertThat(connections).hasValue(0);
    }

    /** Shows that the tests above would notice a connection. */
    @Test
    void completeSettingsReachTheConfiguredAddress() {
        startupError(Map.of(
                "CUN_DB_APP_PASSWORD", "invented",
                "CUN_DB_MIGRATION_PASSWORD", "invented"));

        assertThat(connections).hasPositiveValue();
    }

    private Throwable startupError(Map<String, String> variables) {
        var all = new HashMap<String, Object>(variables);
        all.put("CUN_DB_HOST", database.getInetAddress().getHostAddress());
        all.put("CUN_DB_PORT", database.getLocalPort());
        var environment = new StandardEnvironment() {
            @Override
            protected void customizePropertySources(MutablePropertySources sources) {
                sources.addLast(new SystemEnvironmentPropertySource(SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, all));
            }
        };
        var error = catchThrowable(() -> new SpringApplicationBuilder(CunApplication.class)
                .environment(environment)
                .run("--server.port=0")
                .close());
        assertThat(error).as("the application must not start").isNotNull();
        return error;
    }
}
