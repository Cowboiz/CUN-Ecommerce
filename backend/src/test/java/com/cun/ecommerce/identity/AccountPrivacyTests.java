package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.SeparateProcess;
import com.cun.fixture.TestDatabase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends made-up values through every outcome of a change of name, password and addresses and of an application for a shop, and searches for them, for the phone
 * number, both password hashes, the session IDs and the CSRF tokens in the error answers, the audit log and the logs of the
 * application and the server (ID-30). As in LoginPrivacyTests.
 */
@Tag("database")
@Tag("container")
class AccountPrivacyTests {

    @TempDir
    Path directory;

    private record Run(String log, String serverLog, String entries, List<String> secrets) {

        List<Integer> visible() {
            var text = (log + serverLog + entries).toLowerCase(Locale.ROOT);
            var visible = new ArrayList<Integer>();
            for (int i = 0; i < secrets.size(); i++) {
                if (text.contains(secrets.get(i).toLowerCase(Locale.ROOT))) {
                    visible.add(i);
                }
            }
            return visible;
        }
    }

    @AfterEach
    void removeAccounts() throws Exception {
        TestDatabase.removeAccounts();
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    @Test
    void valuesOfAnAccountStayWhereTheyBelong() throws Exception {
        var run = run();

        assertThat(run.visible()).as("numbers of visible secrets").isEmpty();
        // Not vacuous: every outcome is in the log and can be found from its request.
        for (var line : List.of(
                "wrong|Password not changed: wrong current password",
                "limited|Password change refused: too many attempts",
                "undone|Request failed",
                "changed|Password changed",
                "address-undone|Request failed",
                "shop-undone|Request failed",
                "name-undone|Request failed")) {
            var parts = line.split("\\|");
            assertThat(run.log().lines())
                    .as(line)
                    .anyMatch(it -> it.contains("privacy-" + parts[0]) && it.contains(parts[1]));
        }
        assertThat(run.log()).contains("SQLState 23514");
        assertThat(run.serverLog()).contains("no_entry", "no_address", "no_history", "no_name");
        assertThat(run.entries()).contains("PASSWORD_CHANGED").hasLineCount(1);
    }

    /** Somebody searches for another problem and switches everything on, except what M2_PLAN.md names as unsafe. */
    @Test
    void detailedLogDoesNotShowThemEither() throws Exception {
        var run = run("--logging.level.root=debug", "--logging.level.org.springframework.web=info");

        assertThat(run.log()).contains("\"DEBUG\"");
        assertThat(run.visible()).as("numbers of visible secrets").isEmpty();
    }

    /** Why these loggers stay at INFO. It also shows that the search above finds a value in the log. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "org.hibernate.orm.jdbc.bind=trace",
                "org.springframework.jdbc.core=trace",
                "org.postgresql=trace",
                "org.springframework.web=debug"
            })
    void eachOfTheseLoggersLeaks(String logger) throws Exception {
        assertThat(run("--logging.level." + logger).visible()).contains(0);
    }

    private Run run(String... settings) throws Exception {
        var canary = UUID.randomUUID().toString().replace("-", "");
        // A real mobile number that nothing else in the log can contain by chance is not possible; 8 random digits are
        // close.
        var phone = "09" + (10_000_000 + new SecureRandom().nextInt(90_000_000));
        int before = TestDatabase.serverLog().length();
        // Not as arguments: at DEBUG, Hibernate prints the command line at the start.
        Files.write(directory.resolve("canary.txt"), List.of(canary, phone));

        var log = SeparateProcess.outputOf(Application.class, directory, TestDatabase.settings(), settings);
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!TestDatabase.serverLog().substring(before).contains("no_name") && System.nanoTime() < end) {
            Thread.sleep(100);
        }

        assertThat(Files.readAllLines(directory.resolve("answers.txt")))
                .containsExactly(
                        "name 200",
                        "bad-name 400",
                        "address 201",
                        "address-replaced 200",
                        "bad-address 400",
                        "bad-json 400",
                        "bad-type 400",
                        "missing 404",
                        "bad-password 400",
                        "wrong 400",
                        "undone 500",
                        "changed 204",
                        "limited 429",
                        "address-undone 500",
                        "bad-shop 400",
                        "shop-undone 500",
                        "shop 201",
                        "shop-exists 409",
                        "own-shop 200",
                        "name-undone 500",
                        "address-deleted 204");
        var secrets = new ArrayList<>(List.of(canary, phone));
        secrets.addAll(Files.readAllLines(directory.resolve("secrets.txt")));
        assertThat(secrets).hasSize(8).allMatch(secret -> secret.length() >= 10);
        return new Run(
                log,
                TestDatabase.serverLog().substring(before),
                Files.readString(directory.resolve("entries.txt")),
                secrets);
    }

    /** Starts the application, sends the canary and stops. */
    static class Application {

        private static final String ADDRESSES = "/api/v1/me/addresses";
        private static final List<String> ANSWERS = new ArrayList<>();

        private static Browser browser;
        private static String canary;
        private static String phone;

        public static void main(String[] arguments) throws Exception {
            var values = Files.readAllLines(Path.of("canary.txt"));
            canary = values.getFirst();
            phone = values.getLast();
            var email = "mail" + canary + "@example.test";
            var password = "pass" + canary;
            var newPassword = "new" + canary;
            var secrets = new ArrayList<String>();
            var settings = new ArrayList<>(List.of("--server.port=0", "--spring.config.location=classpath:/"));
            settings.addAll(List.of(arguments));

            try (var context =
                    new SpringApplicationBuilder(CunApplication.class).run(settings.toArray(String[]::new))) {
                var owner = new JdbcTemplate(
                        context.getBean(Flyway.class).getConfiguration().getDataSource());
                var tables = "TRUNCATE audit_log, auth_throttle, spring_session, spring_session_attributes";
                owner.execute(tables);
                var hash = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(password);
                owner.update(
                        "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (uuidv7(), ?, ?, 'An')",
                        email,
                        hash);
                owner.update("INSERT INTO user_role (user_id, role) SELECT id, 'CUSTOMER' FROM user_account");
                browser = new Browser(context.getEnvironment().getProperty("local.server.port", Integer.class), false);
                browser.login(email, password);
                browser.me();
                secrets.addAll(List.of(hash, browser.session(), browser.token()));

                send("name", HttpMethod.PATCH, "/api/v1/me", Map.of("displayName", "Name " + canary));
                send("bad-name", HttpMethod.PATCH, "/api/v1/me", Map.of("displayName", "Name\n" + canary));
                var id = send("address", HttpMethod.POST, ADDRESSES, address(""))
                        .json()
                        .get("id");
                var path = ADDRESSES + "/" + id;
                send("address-replaced", HttpMethod.PUT, path, address("Other "));
                send("bad-address", HttpMethod.PUT, path, address("Line\n"));
                raw("bad-json", HttpMethod.POST, ADDRESSES, json(address("")).replace("}", ""));
                var number = address("");
                number.put("street", List.of(canary));
                send("bad-type", HttpMethod.POST, ADDRESSES, number);
                send("missing", HttpMethod.PUT, ADDRESSES + "/" + UUID.randomUUID(), address(""));

                var change = Map.<String, Object>of("currentPassword", password, "newPassword", newPassword);
                send(
                        "bad-password",
                        HttpMethod.PUT,
                        "/api/v1/me/password",
                        Map.of("currentPassword", password, "newPassword", email));
                send(
                        "wrong",
                        HttpMethod.PUT,
                        "/api/v1/me/password",
                        Map.of("currentPassword", "x" + canary, "newPassword", newPassword));
                refusing(
                        owner,
                        "audit_log",
                        "no_entry",
                        () -> send("undone", HttpMethod.PUT, "/api/v1/me/password", change));
                send("changed", HttpMethod.PUT, "/api/v1/me/password", change);
                browser.me();
                secrets.addAll(List.of(browser.session(), browser.token()));
                owner.update("UPDATE auth_throttle SET attempts = 5 WHERE scope = 'PASSWORD_CHANGE_ACCOUNT'");
                send("limited", HttpMethod.PUT, "/api/v1/me/password", change);

                refusing(
                        owner,
                        "address",
                        "no_address",
                        () -> send("address-undone", HttpMethod.PUT, path, address("Third ")));
                var applications = "/api/v1/shop-applications";
                var shop = Map.of("name", "Shop " + canary, "description", "Line\n" + canary);
                send("bad-shop", HttpMethod.POST, applications, Map.of("name", "A\n" + canary, "description", canary));
                refusing(
                        owner,
                        "shop_history",
                        "no_history",
                        () -> send("shop-undone", HttpMethod.POST, applications, shop));
                send("shop", HttpMethod.POST, applications, shop);
                send("shop-exists", HttpMethod.POST, applications, shop);
                send("own-shop", HttpMethod.GET, "/api/v1/seller/shop", null);
                refusing(
                        owner,
                        "user_account",
                        "no_name",
                        () -> send("name-undone", HttpMethod.PATCH, "/api/v1/me", Map.of("displayName", canary)));
                send("address-deleted", HttpMethod.DELETE, path, null);
                secrets.add(owner.queryForObject("SELECT password_hash FROM user_account", String.class));
                Files.write(
                        Path.of("entries.txt"), owner.queryForList("SELECT a::text FROM audit_log a", String.class));
                owner.execute(tables);
            }
            Files.write(Path.of("secrets.txt"), secrets);
            Files.write(Path.of("answers.txt"), ANSWERS);
        }

        private static void refusing(JdbcTemplate owner, String table, String name, Runnable action) {
            owner.execute("ALTER TABLE " + table + " ADD CONSTRAINT " + name + " CHECK (false) NOT VALID");
            try {
                action.run();
            } finally {
                owner.execute("ALTER TABLE " + table + " DROP CONSTRAINT " + name);
            }
        }

        private static Map<String, Object> address(String prefix) {
            var address = AddressTests.address(prefix + "recipient " + canary);
            address.put("phone", phone);
            address.put("province", "province " + canary);
            address.put("ward", "ward " + canary);
            address.put("street", "street " + canary);
            return address;
        }

        private static String json(Object body) {
            return JsonMapper.shared().writeValueAsString(body);
        }

        private static Answer send(String name, HttpMethod method, String path, Object body) {
            return raw(name, method, path, body == null ? null : json(body));
        }

        /** Checks here, so that a failure cannot print the values. The user may see their own values in a success. */
        private static Answer raw(String name, HttpMethod method, String path, String body) {
            var answer = browser.send(method, path, body, "X-Request-ID", "privacy-" + name);
            var text = answer.headers() + " " + answer.body();
            if (text.contains("$2a$") || answer.status() >= 400 && (text.contains(canary) || text.contains(phone))) {
                throw new AssertionError("The answer '" + name + "' shows a secret");
            }
            ANSWERS.add(name + " " + answer.status());
            return answer;
        }
    }
}
