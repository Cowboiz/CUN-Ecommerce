package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.SeparateProcess;
import com.cun.fixture.TestDatabase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends made-up values through every outcome of a login and a session, and searches for them, for the session ID and for the
 * CSRF token in the answers and in the logs of the application and the server (ID-30). As in RegistrationPrivacyTests.
 */
@Tag("database")
@Tag("container")
class LoginPrivacyTests {

    @TempDir
    Path directory;

    @AfterEach
    void removeAccounts() throws Exception {
        TestDatabase.removeAccounts();
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    @Test
    void valuesOfALoginStayWhereTheyBelong() throws Exception {
        var canary = UUID.randomUUID().toString().replace("-", "");
        int before = TestDatabase.serverLog().length();
        var log = SeparateProcess.outputOf(Application.class, directory, TestDatabase.settings(), canary);
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!TestDatabase.serverLog().substring(before).contains("no_session") && System.nanoTime() < end) {
            Thread.sleep(100);
        }
        var serverLog = TestDatabase.serverLog().substring(before);

        var answers = Files.readAllLines(directory.resolve("answers.txt"));
        assertThat(answers)
                .containsExactly(
                        "accepted 200",
                        "me 200",
                        "old-token 403",
                        "token-in-address 403",
                        "logout 204",
                        "wrong 401",
                        "unknown 401",
                        "bad-values 400",
                        "bad-json 400",
                        "damaged 401",
                        "locked 403",
                        "not-stored 500",
                        "no-account 500",
                        "too-many 429");
        var secrets = new ArrayList<>(Files.readAllLines(directory.resolve("secrets.txt")));
        // Session ID, CSRF tokens before, during and after the login, hash. A failure must not print them either.
        assertThat(secrets.size()).isEqualTo(5);
        assertThat(secrets.contains("") || secrets.contains("null")).isFalse();
        secrets.add(canary);
        for (var secret : secrets) {
            assertThat((log + serverLog).toLowerCase(Locale.ROOT).contains(secret.toLowerCase(Locale.ROOT)))
                    .as("secret %d is in a log", secrets.indexOf(secret))
                    .isFalse();
        }

        // What happened can still be explained.
        assertThat(serverLog).contains("no_session");
        var account = Files.readString(directory.resolve("account.txt"));
        var entries = log.lines()
                .filter(line -> !line.isBlank())
                .map(JsonMapper.shared()::readTree)
                .toList();
        assertThat(entry(entries, "accepted", "Login succeeded")
                        .path("accountId")
                        .asString(""))
                .isEqualTo(account);
        assertThat(entry(entries, "wrong", "Login failed: wrong password")
                        .path("accountId")
                        .asString(""))
                .isEqualTo(account);
        assertThat(entry(entries, "wrong", "Login failed: wrong password")
                        .path("clientAddress")
                        .asString(""))
                .isNotEmpty();
        assertThat(entry(entries, "unknown", "Login failed: unknown address").has("accountId"))
                .isFalse();
        assertThat(entry(entries, "damaged", "Login failed: the stored")
                        .path("accountId")
                        .asString(""))
                .isEqualTo(account);
        assertThat(entry(entries, "too-many", "Login refused").path("limit").asString(""))
                .isEqualTo("LOGIN_ACCOUNT_AND_ADDRESS");
        // The line about the whole request names the account exactly when the request had a login.
        for (var id : List.of("accepted", "me", "logout")) {
            assertThat(entry(entries, id, " /api/v1/auth/").path("accountId").asString(""))
                    .as(id)
                    .isEqualTo(account);
        }
        for (var id : List.of("wrong", "unknown", "locked", "no-account", "too-many")) {
            assertThat(entry(entries, id, " /api/v1/auth/").has("accountId"))
                    .as(id)
                    .isFalse();
        }
        assertThat(entry(entries, "not-stored", "Request failed").toString()).contains("SQLState 23514");
        assertThat(entry(entries, "no-account", "Request failed").toString()).contains("SQLState 42P01");
    }

    private static JsonNode entry(List<JsonNode> entries, String requestId, String message) {
        return entries.stream()
                .filter(entry -> entry.path("requestId").asString("").equals("privacy-" + requestId))
                .filter(entry -> entry.path("message").asString("").contains(message))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No line of " + requestId + " with: " + message));
    }

    /** Starts the application, sends the canary and stops. */
    static class Application {

        private static final List<String> ANSWERS = new ArrayList<>();

        public static void main(String[] arguments) throws Exception {
            var canary = arguments[0];
            var email = "mail" + canary + "@example.test";
            var password = "pass" + canary;
            try (var context = new SpringApplicationBuilder(CunApplication.class)
                    .run("--server.port=0", "--spring.config.location=classpath:/")) {
                var owner = new JdbcTemplate(
                        context.getBean(Flyway.class).getConfiguration().getDataSource());
                owner.execute("TRUNCATE auth_throttle, spring_session, spring_session_attributes");
                var hash = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(password);
                var account = owner.queryForObject(
                        "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (uuidv7(), ?, ?, ?) RETURNING id",
                        String.class,
                        email,
                        hash,
                        "Name" + canary);
                Files.writeString(Path.of("account.txt"), account);
                var port = context.getEnvironment().getProperty("local.server.port", Integer.class);
                var browser = new Browser(port, false);
                browser.me();
                var secrets = new ArrayList<>(List.of(hash, browser.token()));

                keep("accepted", browser.login(email, password, "X-Request-ID", "privacy-accepted"), null);
                secrets.add(browser.session());
                keep("me", browser.me("X-Request-ID", "privacy-me"), null);
                secrets.add(browser.token());
                var ofUser = browser.token();
                browser.cookies.put("XSRF-TOKEN", secrets.get(1));
                keep(
                        "old-token",
                        browser.send(HttpMethod.POST, "/api/v1/auth/logout", null, "X-Request-ID", "privacy-old-token"),
                        canary);
                browser.cookies.remove("XSRF-TOKEN");
                keep(
                        "token-in-address",
                        browser.send(
                                HttpMethod.POST,
                                "/api/v1/auth/logout?_csrf=" + ofUser,
                                null,
                                "X-Request-ID",
                                "privacy-token-in-address"),
                        ofUser);
                browser.cookies.put("XSRF-TOKEN", ofUser);
                keep(
                        "logout",
                        browser.send(HttpMethod.POST, "/api/v1/auth/logout", null, "X-Request-ID", "privacy-logout"),
                        canary);
                browser.me();
                secrets.add(browser.token());
                Files.write(Path.of("secrets.txt"), secrets);

                keep("wrong", browser.login(email, "x" + password, "X-Request-ID", "privacy-wrong"), canary);
                keep("unknown", browser.login("x" + email, password, "X-Request-ID", "privacy-unknown"), canary);
                keep(
                        "bad-values",
                        browser.login(email + "@", password.repeat(3), "X-Request-ID", "privacy-bad-values"),
                        canary);
                keep(
                        "bad-json",
                        browser.send(
                                HttpMethod.POST,
                                "/api/v1/auth/login",
                                "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"" + canary,
                                "X-Request-ID",
                                "privacy-bad-json"),
                        canary);

                owner.update("UPDATE user_account SET password_hash = '{bcrypt}' || ?", password);
                keep("damaged", browser.login(email, password, "X-Request-ID", "privacy-damaged"), canary);
                owner.update("UPDATE user_account SET password_hash = ?, status = 'LOCKED'", hash);
                keep("locked", browser.login(email, password, "X-Request-ID", "privacy-locked"), canary);
                owner.update("UPDATE user_account SET status = 'ACTIVE'");

                owner.execute("ALTER TABLE spring_session ADD CONSTRAINT no_session CHECK (false) NOT VALID");
                try {
                    keep("not-stored", browser.login(email, password, "X-Request-ID", "privacy-not-stored"), canary);
                } finally {
                    owner.execute("ALTER TABLE spring_session DROP CONSTRAINT no_session");
                }

                browser.login(email, password);
                browser.me();
                owner.execute("ALTER TABLE user_account RENAME TO gone");
                try {
                    keep("no-account", browser.me("X-Request-ID", "privacy-no-account"), canary);
                } finally {
                    owner.execute("ALTER TABLE gone RENAME TO user_account");
                }

                for (int i = 0; i < 5; i++) {
                    browser.login(email, "x" + password);
                }
                keep("too-many", browser.login(email, password, "X-Request-ID", "privacy-too-many"), canary);
                owner.execute("TRUNCATE auth_throttle, spring_session, spring_session_attributes");
            }
            Files.write(Path.of("answers.txt"), ANSWERS);
        }

        /** Checks here, so that a failure cannot print the values. */
        private static void keep(String name, Answer answer, String forbidden) {
            var text = answer.headers() + " " + answer.body();
            if (forbidden != null && text.contains(forbidden) || text.contains("$2a$")) {
                throw new AssertionError("The answer '" + name + "' shows a secret");
            }
            ANSWERS.add(name + " " + answer.status());
        }
    }
}
