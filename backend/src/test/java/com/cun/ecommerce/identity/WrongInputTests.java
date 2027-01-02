package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.TestDatabase;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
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
 *
 * <p>Everything else about a request is good: the login, the link, the current password, the address. So the one bad value is the
 * only possible reason for a refusal, and the code must be the one of the contract.
 */
@ExtendWith(OutputCaptureExtension.class)
@Tag("database")
@Tag("container")
class WrongInputTests extends PasswordResetTestBase {

    private static final String ACCEPTED = "accepted";
    private static final String MALFORMED = "400 MALFORMED_REQUEST";

    /** Without the token of a link and the email address, which depend on the request. */
    private static final Map<String, String> VALID = Map.ofEntries(
            Map.entry("password", PASSWORD),
            Map.entry("currentPassword", PASSWORD),
            Map.entry("newPassword", NEW_PASSWORD),
            Map.entry("displayName", "An"),
            Map.entry("recipient", "An"),
            Map.entry("phone", "0912345678"),
            Map.entry("province", "A"),
            Map.entry("ward", "B"),
            Map.entry("street", "C"),
            Map.entry("name", "Shop"),
            Map.entry("description", "Text"));

    private final String canary = "canary" + UUID.randomUUID().toString().replace("-", "");
    private UUID address;
    private String link;

    @AfterEach
    void removeEntries() {
        owner.execute("TRUNCATE audit_log");
    }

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
        assertThat(bodies()).hasSizeGreaterThanOrEqualTo(9);
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("bodies")
    void unusableValuesNeverReachAStatement(String method, String path, List<String> fields, CapturedOutput output)
            throws Exception {
        int before = TestDatabase.serverLog().length();
        var problems = new ArrayList<String>();

        // Without a bad value the same request works.
        check(method, path, fields, "", "nothing wrong", null, problems);
        for (var field : fields) {
            var values = new LinkedHashMap<String, String>();
            // Long enough for a password, if somebody turned it into a text.
            values.put("number", "8261937405182736");
            values.put("list", "[\"" + canary + "\"]");
            values.put("object", "{\"a\":\"" + canary + "\"}");
            values.put("wrong scalar", field.equals("isDefault") ? "\"" + canary + "\"" : "true");
            values.put("half a character", "\"" + canary + "\\ud800\"");
            values.put("long", "\"" + canary.repeat(50) + "\"");
            values.put("NUL", "\"" + canary + "\\u0000\"");
            values.put("empty", "\"\"");
            values.put("null", "null");
            values.forEach((kind, value) -> check(method, path, fields, field, kind, value, problems));
        }
        check(method, path, fields, "", "text instead of an object", "\"" + canary + "\"", problems);

        assertThat(problems).isEmpty();
        assertThat(errorsOfTheServerSince(before)).isEmpty();
        assertThat(output.toString().contains(canary)).as("canary in the log").isFalse();
        // Not vacuous: the requests did reach the application.
        assertThat(output.toString().contains(method + " " + path.replace("{id}", address.toString()) + " 400"))
                .isTrue();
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
                assertThat(outcome(send(browser, method, "/api/v1/me/addresses/" + id, body)))
                        .as(id)
                        .isEqualTo("400 VALIDATION_FAILED [id]");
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
            assertRefused(guest.me(), 401, "UNAUTHENTICATED");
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
            List<String> problems) {
        prepare();
        var body = field.isEmpty() && value != null
                ? value
                : fields.stream()
                        .map(it -> "\"" + it + "\":" + (it.equals(field) ? value : valid(it, path)))
                        .collect(Collectors.joining(",", "{", "}"));
        var before = content();
        var answer = browser.send(HttpMethod.valueOf(method), path.replace("{id}", address.toString()), body);

        var name = field + ", " + kind + ": ";
        var expected = value == null ? ACCEPTED : expected(path, field, kind);
        if (!outcome(answer).equals(expected)) {
            problems.add(name + outcome(answer) + " instead of " + expected);
        }
        if (answer.status() >= 400) {
            if ((answer.headers() + answer.body()).contains(canary)) {
                problems.add(name + "the answer shows the value");
            }
            // Also: a link that was sent with a bad password still works.
            if (!content().equals(before)) {
                problems.add(name + "refused, but something has changed");
            }
        }
    }

    /** From docs/API_CONTRACT.md: another JSON type is MALFORMED_REQUEST, a missing value or a broken rule VALIDATION_FAILED. */
    private static String expected(String path, String field, String kind) {
        if (field.isEmpty()
                || List.of("number", "list", "object", "wrong scalar").contains(kind)) {
            return MALFORMED;
        }
        if (field.equals("isDefault")) {
            // The only value that may be missing. The others are texts here.
            return kind.equals("null") ? ACCEPTED : MALFORMED;
        }
        if (field.equals("description") && kind.equals("empty")) {
            return ACCEPTED;
        }
        if (field.equals("token") && !kind.equals("null")) {
            return "400 RESET_LINK_INVALID";
        }
        // A password may contain any character, so this is only another password.
        if (kind.equals("NUL") && field.equals("currentPassword")) {
            return "400 CURRENT_PASSWORD_WRONG";
        }
        if (kind.equals("NUL") && field.equals("password") && path.endsWith("/login")) {
            return "401 INVALID_CREDENTIALS";
        }
        if (kind.equals("NUL") && field.toLowerCase(Locale.ROOT).endsWith("password")) {
            return ACCEPTED;
        }
        return "400 VALIDATION_FAILED [" + field + "]";
    }

    /** Status, code and the names of the wrong fields. One field can break several rules. */
    private static String outcome(Answer answer) {
        if (answer.status() < 400) {
            return ACCEPTED;
        }
        var problem = JsonMapper.shared().readTree(answer.body());
        var wrong = problem.path("errors").values().stream()
                .map(error -> error.path("field").asString())
                .distinct()
                .toList();
        return answer.status() + " " + problem.path("code").asString() + (wrong.isEmpty() ? "" : " " + wrong);
    }

    /** The state in which every request with good values works, whatever the request before has done. */
    private void prepare() {
        owner.execute("TRUNCATE auth_throttle, password_reset_token, address, audit_log, shop_history, shop");
        owner.update("DELETE FROM user_role WHERE user_id <> ?", account);
        owner.update("DELETE FROM user_account WHERE id <> ?", account);
        sql.update("UPDATE user_account SET password_hash = ? WHERE id = ?", HASH, account);
        address = sql.queryForObject("""
                INSERT INTO address (user_id, recipient, phone, province, ward, street, is_default)
                VALUES (?, 'An', '0912345678', 'A', 'B', 'C', true) RETURNING id""", UUID.class, account);
        link = newToken(account);
        // A reset ends the login. This also gets a new CSRF token.
        if (browser.me().status() != 200) {
            browser = new Browser(port);
            assertLoggedIn(browser.login(EMAIL, PASSWORD));
            browser.me();
        }
    }

    private String valid(String field, String path) {
        var value = switch (field) {
            case "isDefault" -> null;
            case "token" -> link;
            case "email" -> path.endsWith("/login") ? EMAIL : "new@example.test";
            default -> {
                assertThat(VALID).as("valid examples").containsKey(field);
                yield VALID.get(field);
            }
        };
        return value == null ? "false" : "\"" + value + "\"";
    }

    private List<Object> content() {
        return List.of(
                state(),
                sql.queryForObject("SELECT count(*) FROM user_account", Integer.class),
                sql.queryForList("SELECT a::text FROM address a ORDER BY id", String.class),
                sql.queryForList("SELECT s::text FROM shop s", String.class),
                sql.queryForList("SELECT h::text FROM shop_history h", String.class));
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
