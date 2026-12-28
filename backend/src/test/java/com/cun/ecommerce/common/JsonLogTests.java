package com.cun.ecommerce.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.ApiClient;
import com.cun.fixture.ErrorEndpoints;
import com.cun.fixture.SeparateProcess;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Uses the log settings of the packaged application, not those of the tests. Runs in a separate process, because
 * logging is configured only once per process: another test could have done it already.
 */
class JsonLogTests {

    private static final List<String> FAILURES =
            List.of("json-log-failure", "json-log-async-failure", "json-log-filter-failure");

    private static final String UUID = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    private static final String DISPATCH = "dispatch ";

    /** How Tomcat handles each request, over real HTTP. */
    private static final Map<String, List<String>> DISPATCHES = Map.of(
            "json-log-ok", List.of("REQUEST"),
            "json-log-failure", List.of("REQUEST"),
            "json-log-async", List.of("REQUEST", "ASYNC"),
            "json-log-async-failure", List.of("REQUEST", "ASYNC"),
            "json-log-filter-failure", List.of("REQUEST", "ERROR"));

    @Test
    void everyLineIsOneJsonObjectWithTheRequestId(@TempDir Path directory) throws Exception {
        var output = SeparateProcess.outputOf(Application.class, directory, "nodb");

        // Everything, also the start: a log collector cannot read a line that is not JSON.
        var entries = output.lines()
                .filter(line -> !line.isBlank())
                .map(JsonMapper.shared()::readTree)
                .toList();

        assertThat(of("json-log-ok", entries)).singleElement().satisfies(completion -> {
            assertThat(completion.at("/@timestamp").asString()).endsWith("Z");
            assertThat(completion.at("/log/level").asString()).isEqualTo("INFO");
            assertThat(completion.at("/log/logger").asString()).isEqualTo(RequestIdFilter.class.getName());
            assertThat(completion.at("/service/name").asString()).isEqualTo("cun-backend");
            assertThat(completion.at("/message").asString()).startsWith("GET /test/ok 200 ");
            assertThat(completion.at("/method").asString()).isEqualTo("GET");
            assertThat(completion.at("/path").asString()).isEqualTo("/test/ok");
            assertThat(completion.at("/status").asInt()).isEqualTo(200);
            assertThat(completion.at("/durationMs").isIntegralNumber()).isTrue();
            assertThat(completion.toString()).doesNotContain(ErrorEndpoints.SECRET);
        });

        // No exceptions to this rule. Also covers requests that Tomcat cannot read: it would quote them, once per
        // process.
        assertThat(output).doesNotContain(ErrorEndpoints.SECRET);

        var correlations = new HashSet<String>();
        DISPATCHES.forEach((id, dispatches) -> {
            var lines = entries.stream()
                    .filter(entry -> entry.path("requestId").asString("").equals(id))
                    .toList();
            assertDispatches(
                    id,
                    lines.stream()
                            .map(entry -> entry.path("message").asString())
                            .toList());
            assertOneCorrelation(
                    id,
                    lines.stream()
                            .map(entry -> entry.path("correlationId").asString(""))
                            .toList(),
                    correlations);
        });

        // The stack trace has many lines, but stays inside one object.
        for (var id : FAILURES) {
            assertThat(of(id, entries)).as(id).hasSize(2).first().satisfies(error -> {
                assertThat(error.at("/log/level").asString()).isEqualTo("ERROR");
                assertThat(error.at("/error/stack_trace").asString())
                        .contains("IllegalStateException", "java.sql.SQLException", "ErrorEndpoints.failure(", "\n");
            });
        }
    }

    @Test
    void developmentProfileLogsReadableText(@TempDir Path root) throws Exception {
        // The profile reads this file relative to the working directory.
        var infrastructure = Files.createDirectory(root.resolve("infrastructure"));
        Files.writeString(infrastructure.resolve(".env.backend"), """
                CUN_DB_MIGRATION_PASSWORD=invented
                CUN_DB_APP_PASSWORD=invented
                """);

        var output =
                SeparateProcess.outputOf(Application.class, Files.createDirectory(root.resolve("backend")), "dev,nodb");

        assertThat(output.lines().filter(line -> line.contains("[json-log-ok]") && !line.contains(DISPATCH)))
                .singleElement()
                .asString()
                .contains(" INFO ", "GET /test/ok 200 ");
        assertThat(output).doesNotContain("{\"@timestamp\"", ErrorEndpoints.SECRET);
        for (var id : FAILURES) {
            assertThat(output.lines().filter(line -> line.contains(" ERROR ") && line.contains("[" + id + "]")))
                    .hasSize(1);
        }
        var correlations = new HashSet<String>();
        DISPATCHES.forEach((id, dispatches) -> {
            var lines = output.lines()
                    .filter(line -> line.contains("[" + id + "] "))
                    .toList();
            assertDispatches(
                    id,
                    lines.stream()
                            .map(line -> line.replaceFirst(".*(?=" + DISPATCH + ")", ""))
                            .toList());
            assertOneCorrelation(
                    id,
                    lines.stream()
                            .map(line -> line.replaceFirst(".*\\[" + id + "] \\[([^]]*)].*", "$1"))
                            .toList(),
                    correlations);
        });
        assertThat(output).contains("java.lang.IllegalStateException", "at com.cun.fixture.ErrorEndpoints.failure(");
    }

    private static List<JsonNode> of(String requestId, List<JsonNode> entries) {
        return entries.stream()
                .filter(entry -> entry.path("requestId").asString("").equals(requestId))
                .filter(entry -> !entry.path("message").asString().startsWith(DISPATCH))
                .toList();
    }

    /** Not vacuous: the container has really dispatched the request a second time. */
    private static void assertDispatches(String id, List<String> messages) {
        assertThat(messages.stream().filter(message -> message.startsWith(DISPATCH)))
                .as(id)
                .containsExactlyElementsOf(
                        DISPATCHES.get(id).stream().map(type -> DISPATCH + type).toList());
    }

    /** The same in all lines of a request, and another one for each request. */
    private static void assertOneCorrelation(String id, List<String> found, Set<String> others) {
        assertThat(new HashSet<>(found)).as(id).singleElement().asString().matches(UUID);
        assertThat(others.add(found.getFirst())).as(id).isTrue();
    }

    /** Writes a line for every dispatch, directly behind {@link RequestIdFilter}. */
    static class Dispatches {

        @Bean
        FilterRegistrationBean<Filter> dispatches() {
            var registration = new FilterRegistrationBean<Filter>((request, response, chain) -> {
                LoggerFactory.getLogger(Dispatches.class).info(DISPATCH + request.getDispatcherType());
                chain.doFilter(request, response);
            });
            registration.setDispatcherTypes(EnumSet.allOf(DispatcherType.class));
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
            return registration;
        }
    }

    /** Starts the application, sends requests and stops. */
    static class Application {

        public static void main(String[] arguments) throws IOException {
            // The top level only: leaves out the folder "config" with the settings for tests.
            try (var context = new SpringApplicationBuilder(
                            CunApplication.class, ErrorEndpoints.class, Dispatches.class)
                    .run(
                            "--server.port=0",
                            "--server.shutdown=graceful",
                            "--spring.config.location=classpath:/",
                            "--spring.profiles.active=" + arguments[0])) {
                int port = context.getEnvironment().getProperty("local.server.port", Integer.class);
                sendRaw(port, "/illegal{character?token=" + ErrorEndpoints.SECRET, "");
                sendRaw(port, "/test/ok", "Cookie: session=\"" + ErrorEndpoints.SECRET + "\r\n");
                sendRaw(port, "/test/search?q=%zz" + ErrorEndpoints.SECRET, "");
                var api = new ApiClient(port);
                api.get("/test/ok?token=" + ErrorEndpoints.SECRET, "X-Request-ID", "json-log-ok");
                api.get("/test/async", "X-Request-ID", "json-log-async");
                api.get("/test/failure", "X-Request-ID", "json-log-failure");
                api.get("/test/async-failure", "X-Request-ID", "json-log-async-failure");
                api.get("/test/ok", "X-Request-ID", "json-log-filter-failure", ErrorEndpoints.FAIL_HEADER, "runtime");
            }
        }

        /** An HTTP client would refuse to send these. */
        private static void sendRaw(int port, String target, String headers) throws IOException {
            try (var socket = new Socket("localhost", port)) {
                var request =
                        "GET " + target + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n" + headers + "\r\n";
                socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
                socket.getInputStream().readAllBytes();
            }
        }
    }
}
