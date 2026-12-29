package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.cun.fixture.Browser;
import com.cun.fixture.TestDatabase;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends unusable values in every field of every request body to a real PostgreSQL. No setting keeps a value of the wrong type out
 * of the server log, so it must be refused before it reaches a statement (ID-30). Endpoints and fields come from the contract:
 * a new one is tested without a change here, or this test asks for a valid example of its value.
 */
@ExtendWith(OutputCaptureExtension.class)
@Tag("database")
@Tag("container")
class WrongInputTests extends LoginTestBase {

    private static final Map<String, String> VALID = Map.ofEntries(
            Map.entry("email", "\"somebody@example.test\""),
            Map.entry("password", "\"" + PASSWORD + "\""),
            Map.entry("currentPassword", "\"" + PASSWORD + "\""),
            Map.entry("newPassword", "\"seven-green-umbrellas\""),
            Map.entry("token", "\"" + "A".repeat(43) + "\""),
            Map.entry("displayName", "\"An\""),
            Map.entry("recipient", "\"An\""),
            Map.entry("phone", "\"0912345678\""),
            Map.entry("province", "\"A\""),
            Map.entry("ward", "\"B\""),
            Map.entry("street", "\"C\""),
            Map.entry("isDefault", "false"));

    private final String canary = "canary" + UUID.randomUUID().toString().replace("-", "");

    static Stream<Arguments> bodies() throws IOException {
        var contract =
                JsonMapper.shared().readTree(Path.of("../docs/openapi.json").toFile());
        return contract.get("paths").properties().stream()
                .flatMap(path -> path.getValue().properties().stream()
                        .filter(operation -> operation.getValue().has("requestBody"))
                        .map(operation -> Arguments.of(
                                operation.getKey().toUpperCase(),
                                path.getKey(),
                                fields(contract, operation.getValue().get("requestBody")))));
    }

    private static List<String> fields(JsonNode contract, JsonNode body) {
        var name = body.at("/content/application~1json/schema/$ref").asString().replaceFirst(".*/", "");
        return List.copyOf(
                contract.at("/components/schemas/" + name + "/properties").propertyNames());
    }

    @Test
    void contractHasBodies() throws IOException {
        assertThat(bodies()).hasSizeGreaterThanOrEqualTo(8);
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("bodies")
    void unusableValuesNeverReachAStatement(String method, String path, List<String> fields, CapturedOutput output)
            throws Exception {
        assertThat(VALID).containsKeys(fields.toArray(String[]::new));
        browser.login(EMAIL, PASSWORD);
        var address = path.replace("{id}", UUID.randomUUID().toString());
        int before = TestDatabase.serverLog().length();
        var problems = new ArrayList<String>();

        for (var field : fields) {
            // A wrong type is always an error.
            var values = new LinkedHashMap<String, String>();
            values.put("number", "20261229");
            values.put("list", "[\"" + canary + "\"]");
            values.put("object", "{\"a\":\"" + canary + "\"}");
            values.put("wrong scalar", VALID.get(field).startsWith("\"") ? "true" : "\"" + canary + "\"");
            values.put("half a character", "\"" + canary + "\\ud800\"");
            values.put("long", "\"" + canary.repeat(50) + "\"");
            values.forEach((kind, value) -> check(method, address, fields, field, kind, value, true, problems));
            // A password may contain any character, and a missing "isDefault" is allowed. But no error of the server.
            for (var value : List.of("\"" + canary + "\\u0000\"", "\"\"", "null")) {
                check(method, address, fields, field, value.contains("u0000") ? "NUL" : value, value, false, problems);
            }
        }
        check(method, address, fields, "", "text instead of an object", "\"" + canary + "\"", true, problems);

        assertThat(problems).isEmpty();
        assertThat(errorsOfTheServerSince(before)).isEmpty();
        assertThat(output.toString().contains(canary)).as("canary in the log").isFalse();
        // Not vacuous: the requests did reach the application.
        assertThat(output.toString().contains(method + " " + address + " 400")).isTrue();
    }

    /** An ID in the path is the other way in. The path itself may be in the log, so nothing private belongs there. */
    @Test
    void unusableIdNeverReachesAStatement() throws Exception {
        // The check of the contract knows only addresses with a possible ID.
        browser = new Browser(port, false);
        browser.login(EMAIL, PASSWORD);
        int before = TestDatabase.serverLog().length();

        for (var id :
                List.of("1", "x", "%27", "0193f0a1-0000-7000-8000-00000000000g", "%F0%9F%98%80", "a".repeat(300))) {
            for (var method : List.of(HttpMethod.PUT, HttpMethod.DELETE)) {
                var body = method == HttpMethod.PUT ? AddressTests.address("An") : null;
                assertThat(send(browser, method, "/api/v1/me/addresses/" + id, body)
                                .status())
                        .as(id)
                        .isEqualTo(400);
            }
        }

        assertThat(errorsOfTheServerSince(before)).isEmpty();
    }

    /** A client can put anything into its cookie. The ID is compared as text, so this is only an unknown session. */
    @Test
    void unusableCookieCausesNoError() throws Exception {
        int before = TestDatabase.serverLog().length();

        for (var value : List.of("x", "'", "a".repeat(2000), "0193f0a1-0000-7000-8000-000000000001")) {
            var guest = new Browser(port);
            guest.cookies.put("__Host-CUN_SESSION", value);
            guest.cookies.put("CUN_SESSION", value);
            assertThat(guest.me().status()).isEqualTo(401);
        }

        assertThat(errorsOfTheServerSince(before)).isEmpty();
    }

    /** Collects kinds instead of values, so that a failure prints no input. */
    private void check(
            String method,
            String path,
            List<String> fields,
            String field,
            String kind,
            String value,
            boolean mustBeRefused,
            List<String> problems) {
        // The limits are not the subject.
        owner.execute("TRUNCATE auth_throttle");
        var body = field.isEmpty()
                ? value
                : fields.stream()
                        .map(it -> "\"" + it + "\":" + (it.equals(field) ? value : VALID.get(it)))
                        .collect(Collectors.joining(",", "{", "}"));
        // A login or a new password takes the token away. Without one, the request would end before its body is read.
        if (browser.token() == null) {
            browser.me();
        }
        var answer = browser.send(HttpMethod.valueOf(method), path, body);
        boolean expected = mustBeRefused ? answer.status() == 400 : answer.status() < 500;
        if (!expected) {
            problems.add(field + ", " + kind + ": status " + answer.status());
        }
        if (answer.status() >= 400 && (answer.headers() + answer.body()).contains(canary)) {
            problems.add(field + ", " + kind + ": the answer shows the value");
        }
    }

    /**
     * Ends with one error of its own. It shows that the log is read up to here, and that the search finds exactly what a
     * missing check would cause.
     */
    private List<String> errorsOfTheServerSince(int position) throws Exception {
        var mark = "mark" + UUID.randomUUID();
        assertThat(catchThrowable(() -> sql.queryForObject("SELECT ?::uuid", UUID.class, mark)))
                .isNotNull();
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        List<String> errors;
        do {
            Thread.sleep(50);
            errors = TestDatabase.serverLog()
                    .substring(position)
                    .lines()
                    .filter(line -> line.contains("ERROR:"))
                    .toList();
        } while (errors.stream().noneMatch(line -> line.contains(mark)) && System.nanoTime() < end);
        assertThat(errors).as("own error").isNotEmpty();
        assertThat(errors.getLast().contains("invalid input syntax for type uuid: \"" + mark))
                .as("own error is the last one")
                .isTrue();
        // Without the values that they quote.
        return errors.subList(0, errors.size() - 1).stream()
                .map(line -> line.replaceAll("\"[^\"]*\"", "***"))
                .toList();
    }
}
