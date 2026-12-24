package com.cun.ecommerce.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.ApiClient;
import com.cun.fixture.ErrorEndpoints;
import com.cun.fixture.SeparateProcess;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Uses the log settings of the packaged application, not those of the tests. Runs in a separate process, because
 * logging is configured only once per process: another test could have done it already.
 */
class JsonLogTests {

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

        // Tomcat reports such requests itself, once per process, and would quote them. Exceptions are the exception:
        // their messages stay in the log, because without them nobody could find the cause.
        assertThat(entries.stream()
                        .filter(entry -> !entry.path("requestId").asString("").equals("json-log-failure"))
                        .map(JsonNode::toString))
                .noneMatch(entry -> entry.contains(ErrorEndpoints.SECRET));

        // The stack trace has many lines, but stays inside one object.
        assertThat(of("json-log-failure", entries)).hasSize(2).first().satisfies(error -> {
            assertThat(error.at("/log/level").asString()).isEqualTo("ERROR");
            assertThat(error.at("/error/stack_trace").asString()).contains("IllegalStateException", "\n");
        });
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

        assertThat(output.lines().filter(line -> line.contains("[json-log-ok]")))
                .singleElement()
                .asString()
                .contains(" INFO ", "GET /test/ok 200 ");
        assertThat(output).doesNotContain("{\"@timestamp\"");
    }

    private static List<JsonNode> of(String requestId, List<JsonNode> entries) {
        return entries.stream()
                .filter(entry -> entry.path("requestId").asString("").equals(requestId))
                .toList();
    }

    /** Starts the application, sends two requests and stops. */
    static class Application {

        public static void main(String[] arguments) throws IOException {
            // The top level only: leaves out the folder "config" with the settings for tests.
            try (var context = new SpringApplicationBuilder(CunApplication.class, ErrorEndpoints.class)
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
                api.get("/test/failure", "X-Request-ID", "json-log-failure");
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
