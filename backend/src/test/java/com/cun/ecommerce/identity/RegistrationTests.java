package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.cun.ecommerce.CunApplication;
import com.cun.ecommerce.identity.internal.application.PasswordHasher;
import com.cun.ecommerce.identity.internal.persistence.AttemptCounter;
import com.cun.fixture.ApiClient;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.OpenApiContract;
import com.cun.fixture.TestDatabase;
import java.net.InetAddress;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Registration over HTTP with a real database: accounts, parallel requests and the limit per address. */
@Tag("database")
// Ten parallel requests also succeed on a slow computer. PasswordHasherTests covers the waiting time.
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "cun.identity.password-hashing.max-wait=60s")
class RegistrationTests {

    private static final String PATH = "/api/v1/auth/register";
    private static final String PASSWORD = "violet-kettle-on-a-boat";
    private static final int LIMIT = 10;

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate sql;

    @Autowired
    Flyway flyway;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    AttemptCounter counter;

    @Autowired
    ScheduledTaskHolder schedule;

    @MockitoSpyBean
    PasswordHasher passwords;

    JdbcTemplate owner;

    ApiClient api;

    @DynamicPropertySource
    static void databaseOfThisRun(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @BeforeEach
    void emptyTables() {
        owner = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        owner.execute(
                "TRUNCATE user_account, user_role, password_reset_token, address, shop_history, shop, auth_throttle");
        api = new ApiClient(port);
    }

    @AfterAll
    static void cleanUp(@Autowired Flyway flyway) throws Exception {
        new JdbcTemplate(flyway.getConfiguration().getDataSource())
                .execute(
                        "TRUNCATE user_account, user_role, password_reset_token, address, shop_history, shop, auth_throttle");
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    // Account

    @Test
    void customerIsCreated() {
        var answer = register("  An.Nguyen+shop@Example.TEST ", PASSWORD, " Ẩn Nguyễn ");

        assertThat(answer.status()).isEqualTo(201);
        assertThat(answer.headers().containsHeader(HttpHeaders.LOCATION)).isFalse();
        assertThat(answer.headers().containsHeader(HttpHeaders.SET_COOKIE)).isFalse();
        assertThat(answer.headers().getFirst(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        var stored = sql.queryForMap("SELECT * FROM user_account");
        assertThat(answer.json())
                .containsOnlyKeys("id", "email", "displayName", "roles")
                .containsEntry("id", stored.get("id").toString())
                .containsEntry("email", "an.nguyen+shop@example.test")
                .containsEntry("displayName", "Ẩn Nguyễn")
                .containsEntry("roles", List.of("CUSTOMER"));
        assertThat(stored)
                .containsEntry("email", "an.nguyen+shop@example.test")
                .containsEntry("display_name", "Ẩn Nguyễn")
                .containsEntry("status", "ACTIVE")
                .containsEntry("security_version", 0);
        assertThat(roles()).containsExactly("CUSTOMER");
        var hash = (String) stored.get("password_hash");
        assertThat(hash).startsWith("{bcrypt}$2a$12$");
        assertThat(passwords.matches(PASSWORD, hash)).isTrue();
        assertThat(answer.body() + answer.headers()).doesNotContain(PASSWORD, hash, "bcrypt");
    }

    /** The accents arrive as separate characters, as from some keyboards. The hash is that of the usual form. */
    @Test
    void passwordIsStoredInItsNormalForm() {
        register("an@example.test", "tie\u0302\u0301ng-vie\u0323\u0302t-de\u0323p-la\u0306\u0301m", "An");

        var hash = sql.queryForObject("SELECT password_hash FROM user_account", String.class);
        assertThat(passwords.matches("tiếng-việt-dẹp-lắm", hash)).isTrue();
        assertThat(passwords.matches("tiếng-việt-dẹp-lắm ", hash)).isFalse();
    }

    @Test
    void clientCannotChooseRoleStatusIdOrVersion() {
        var id = "0193f0a1-0000-7000-8000-000000000001";
        var fields = new HashMap<String, Object>(fields("an@example.test", PASSWORD, "An"));
        fields.putAll(Map.of(
                "id",
                id,
                "role",
                "ADMIN",
                "roles",
                List.of("ADMIN", "SELLER"),
                "status",
                "LOCKED",
                "security_version",
                7,
                "securityVersion",
                7,
                "passwordHash",
                "{noop}x"));

        var answer = send(fields);

        assertThat(answer.status()).isEqualTo(201);
        assertThat(answer.json()).containsEntry("roles", List.of("CUSTOMER"));
        assertThat(roles()).containsExactly("CUSTOMER");
        var stored = sql.queryForMap("SELECT * FROM user_account");
        assertThat(stored).containsEntry("status", "ACTIVE").containsEntry("security_version", 0);
        assertThat(stored.get("id").toString()).isNotEqualTo(id);
        assertThat((String) stored.get("password_hash")).startsWith("{bcrypt}");
    }

    @Test
    void sameAddressInAnotherFormIsTaken() {
        register("an@example.test", PASSWORD, "An");

        var answer = register(" AN@Example.Test", "another-violet-kettle", "Someone");

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.json())
                .containsEntry("code", "EMAIL_TAKEN")
                .containsEntry("detail", "This email address already has an account.")
                .containsEntry("instance", PATH)
                .containsEntry("requestId", answer.requestId());
        assertThat(answer.body()).doesNotContainIgnoringCase("an@example.test");
        assertThat(sql.queryForList("SELECT display_name FROM user_account", String.class))
                .containsExactly("An");
        // Dots and tags are left alone: only the provider knows whether they matter.
        assertThat(register("a.n@example.test", PASSWORD, "An").status()).isEqualTo(201);
        assertThat(register("an+x@example.test", PASSWORD, "An").status()).isEqualTo(201);
    }

    /** A guest with nothing but this API: any GET sets the cookie, also the 401 that a guest gets here. */
    @Test
    void guestGetsAWorkingCsrfTokenAndNoSession() {
        var first = api.get("/api/v1/auth/me");
        assertThat(first.status()).isEqualTo(401);
        var token = first.headers().getFirst(HttpHeaders.SET_COOKIE).replaceFirst("^XSRF-TOKEN=([^;]+).*", "$1");
        assertThat(token).hasSizeGreaterThan(20).doesNotContain("=");

        var answer = api.send(
                HttpMethod.POST,
                PATH,
                JsonMapper.shared().writeValueAsString(fields("an@example.test", PASSWORD, "An")),
                "Content-Type",
                "application/json",
                "Cookie",
                "XSRF-TOKEN=" + token,
                "X-XSRF-TOKEN",
                token);

        assertThat(answer.status()).isEqualTo(201);
        assertThat(answer.headers().getOrEmpty(HttpHeaders.SET_COOKIE)).noneMatch(cookie -> cookie.contains("SESSION"));
        assertThat(api.get("/api/v1/auth/me", "Cookie", "XSRF-TOKEN=" + token).status())
                .isEqualTo(401);
    }

    // Parallel requests and failures

    @Test
    void tenParallelRequestsGiveOneAccount() throws Exception {
        var answers = parallel(
                LIMIT,
                number ->
                        register(number % 2 == 0 ? "an@example.test" : " AN@EXAMPLE.TEST ", PASSWORD, "An " + number));

        assertThat(answers).filteredOn(answer -> answer.status() == 201).hasSize(1);
        assertThat(answers).filteredOn(answer -> answer.status() == 409).hasSize(LIMIT - 1);
        assertThat(answers)
                .filteredOn(answer -> answer.status() == 409)
                .allSatisfy(answer -> assertThat(answer.json()).containsEntry("code", "EMAIL_TAKEN"));
        assertThat(count("user_account")).isEqualTo(1);
        assertThat(roles()).containsExactly("CUSTOMER");
    }

    /** The role is refused by the database, after the account is written in the same transaction. */
    @Test
    void failureOfTheRoleLeavesNoAccountButStaysCounted() {
        owner.execute("ALTER TABLE user_role ADD CONSTRAINT no_customer CHECK (role <> 'CUSTOMER')");
        try {
            var answer = register("an@example.test", PASSWORD, "An");

            // Another broken rule than the unique address, so not EMAIL_TAKEN.
            assertThat(answer.status()).isEqualTo(500);
            assertThat(answer.json()).containsEntry("code", "INTERNAL_ERROR");
            assertThat(answer.body()).doesNotContain("no_customer", "user_role");
            assertThat(count("user_account")).isZero();
            assertThat(attempts()).containsExactly(1);
        } finally {
            owner.execute("ALTER TABLE user_role DROP CONSTRAINT no_customer");
        }
        assertThat(register("an@example.test", PASSWORD, "An").status()).isEqualTo(201);
        assertThat(attempts()).containsExactly(2);
    }

    // Limit per address

    @Test
    void eleventhRegistrationIsRefusedBeforeThePasswordIsHashed() {
        register("an@example.test", PASSWORD, "An");
        // A taken address counts like a free one, so nobody can test addresses without a limit.
        for (int i = 2; i <= LIMIT; i++) {
            assertThat(register("an@example.test", PASSWORD, "An").status()).isEqualTo(409);
        }
        var start = windowStart();

        for (int i = 0; i < 2; i++) {
            var answer = register("new@example.test", PASSWORD, "New");

            assertThat(answer.status()).isEqualTo(429);
            assertThat(answer.headers().getContentType()).hasToString("application/problem+json");
            assertThat(answer.json())
                    .containsEntry("title", "Too Many Requests")
                    .containsEntry("detail", "Too many attempts. Try again later.")
                    .containsEntry("code", "RATE_LIMITED")
                    .containsEntry("requestId", answer.requestId());
            assertThat(Integer.parseInt(answer.headers().getFirst(HttpHeaders.RETRY_AFTER)))
                    .isBetween(3_400, 3_600);
        }
        verify(passwords, times(LIMIT)).hash(anyString());
        assertThat(count("user_account")).isEqualTo(1);
        // Being refused does not extend the window.
        assertThat(windowStart()).isEqualTo(start);
        assertThat(attempts()).containsExactly(LIMIT + 1);
    }

    @Test
    void invalidRequestIsNotCounted() {
        assertThat(register("an@example.test", "too short", "An").status()).isEqualTo(400);

        assertThat(attempts()).isEmpty();
        verify(passwords, never()).hash(anyString());
    }

    @Test
    void oversizedOrWronglyTypedRequestCostsNothing() {
        var json = new String[] {"Content-Type", "application/json"};
        var body = JsonMapper.shared().writeValueAsString(fields("an@example.test", PASSWORD, "An"));

        assertThat(post(body + " ".repeat(64 * 1024), json).status()).isEqualTo(413);
        assertThat(post(body.replace("\"" + PASSWORD + "\"", "123456789012345.5"), json)
                        .status())
                .isEqualTo(400);

        assertThat(count("user_account")).isZero();
        assertThat(attempts()).isEmpty();
        verify(passwords, never()).hash(anyString());
    }

    @Test
    void parallelAttemptsCannotPassTheLimit() throws Exception {
        var counts = parallel(
                40,
                number -> counter.add("TEST", new byte[32], 5, Duration.ofHours(1))
                        .attempts());

        assertThat(counts).filteredOn(count -> count <= 5).containsExactlyInAnyOrder(1, 2, 3, 4, 5);
        assertThat(counts).filteredOn(count -> count > 5).hasSize(35).containsOnly(6);
    }

    @Test
    void newWindowStartsAfterTheEndOfTheOld() {
        for (int i = 0; i < LIMIT + 1; i++) {
            counter.add("REGISTRATION_ADDRESS", localhost(), LIMIT, Duration.ofHours(1));
        }
        moveWindow("59 minutes 50 seconds");
        var refused = register("an@example.test", PASSWORD, "An");
        assertThat(refused.status()).isEqualTo(429);
        assertThat(Integer.parseInt(refused.headers().getFirst(HttpHeaders.RETRY_AFTER)))
                .isBetween(1, 10);

        moveWindow("1 hour");

        assertThat(register("an@example.test", PASSWORD, "An").status()).isEqualTo(201);
        assertThat(attempts()).containsExactly(1);
    }

    /** Only ended windows of this limit, and at most as many as allowed at once. */
    @Test
    void endedWindowsAreDeletedInParts() {
        owner.update("""
                INSERT INTO auth_throttle SELECT 'OLD', sha256(n::text::bytea), now() - interval '61 minutes', 1
                  FROM generate_series(1, 5) n""");
        owner.update("INSERT INTO auth_throttle VALUES ('OLD', sha256('new'), now() - interval '59 minutes', 1)");
        owner.update("INSERT INTO auth_throttle VALUES ('OTHER', sha256('x'), now() - interval '61 minutes', 1)");
        var hour = Duration.ofHours(1);

        assertThat(counter.deleteEnded("OLD", hour, 3)).isEqualTo(3);
        assertThat(counter.deleteEnded("OLD", hour, 3)).isEqualTo(2);
        assertThat(counter.deleteEnded("OLD", hour, 3)).isZero();

        assertThat(sql.queryForList("SELECT scope FROM auth_throttle ORDER BY 1", String.class))
                .containsExactly("OLD", "OTHER");
    }

    /** The hourly job of the application itself, started by hand. */
    @Test
    void jobDeletesEndedWindows() {
        owner.update("""
                INSERT INTO auth_throttle SELECT 'REGISTRATION_ADDRESS', sha256(n::text::bytea), now() - interval '61 minutes', 1
                  FROM generate_series(1, 2500) n""");
        counter.add("REGISTRATION_ADDRESS", localhost(), LIMIT, Duration.ofHours(1));

        assertThat(schedule.getScheduledTasks())
                .filteredOn(task -> task.toString().contains("RegistrationLimit"))
                .singleElement()
                .satisfies(task -> task.getTask().getRunnable().run());

        assertThat(attempts()).containsExactly(1);
        assertThat(sql.queryForObject("SELECT key_hash FROM auth_throttle", byte[].class))
                .isEqualTo(localhost());
    }

    /** A count inside another transaction would disappear with its rollback. */
    @Test
    void counterRefusesToTakePartInATransaction() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(
                        status -> counter.add("TEST", new byte[32], 5, Duration.ofHours(1))))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(attempts()).isEmpty();
    }

    @Test
    void forwardedAddressIsIgnoredWithoutAProxy() {
        for (var header : List.of("X-Forwarded-For", "Forwarded", "X-Real-IP")) {
            register(
                    "an@example.test",
                    PASSWORD,
                    "An",
                    header,
                    header.equals("Forwarded") ? "for=203.0.113.9" : "203.0.113.9");
        }

        assertThat(attempts()).containsExactly(3);
        assertThat(sql.queryForObject("SELECT key_hash FROM auth_throttle", byte[].class))
                .isIn(localhost(), sha256(new byte[8]));
    }

    /**
     * Another start of the application, with the setting of infrastructure/app.yaml. It finds the counts of the first one, and
     * the address that nginx reports is the one that counts.
     */
    @Test
    void countsSurviveARestartAndBelongToTheAddressFromTheProxy() throws Exception {
        for (int i = 0; i < LIMIT; i++) {
            counter.add(
                    "REGISTRATION_ADDRESS",
                    sha256(InetAddress.getByName("203.0.113.9").getAddress()),
                    LIMIT,
                    Duration.ofHours(1));
        }
        var settings = Stream.concat(
                        TestDatabase.settings().entrySet().stream().map(it -> "--" + it.getKey() + "=" + it.getValue()),
                        Stream.of("--server.port=0", "--server.forward-headers-strategy=native"))
                .toArray(String[]::new);

        try (var second = new SpringApplicationBuilder(CunApplication.class).run(settings)) {
            api = new ApiClient(second.getEnvironment().getProperty("local.server.port", Integer.class));

            assertThat(register("an@example.test", PASSWORD, "An", "X-Forwarded-For", "203.0.113.9")
                            .status())
                    .isEqualTo(429);
            assertThat(register("an@example.test", PASSWORD, "An", "X-Forwarded-For", "203.0.113.10")
                            .status())
                    .isEqualTo(201);
            // The same network in two forms.
            register("an@example.test", PASSWORD, "An", "X-Forwarded-For", "2001:db8:1:2::1");
            register("an@example.test", PASSWORD, "An", "X-Forwarded-For", "2001:db8:1:2:ffff::");
        }
        assertThat(attempts()).containsExactly(1, 2, LIMIT + 1);
    }

    private interface Numbered<T> {
        T run(int number);
    }

    /** All start together. */
    private static <T> List<T> parallel(int size, Numbered<T> action) throws Exception {
        var start = new CyclicBarrier(size);
        try (var threads = Executors.newFixedThreadPool(size)) {
            var tasks = IntStream.range(0, size)
                    .<Callable<T>>mapToObj(number -> () -> {
                        start.await(30, TimeUnit.SECONDS);
                        return action.run(number);
                    })
                    .toList();
            var results = Collections.synchronizedList(new ArrayList<T>());
            for (var result : threads.invokeAll(tasks)) {
                results.add(result.get());
            }
            return results;
        }
    }

    private void moveWindow(String age) {
        owner.update("UPDATE auth_throttle SET window_start = now() - ?::interval", age);
    }

    private static byte[] localhost() {
        return sha256(new byte[] {127, 0, 0, 1});
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private List<Integer> attempts() {
        return sql.queryForList("SELECT attempts FROM auth_throttle ORDER BY 1", Integer.class);
    }

    private Object windowStart() {
        return sql.queryForObject("SELECT window_start FROM auth_throttle", java.time.OffsetDateTime.class);
    }

    private int count(String table) {
        return sql.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private List<String> roles() {
        return sql.queryForList("SELECT role FROM user_role", String.class);
    }

    private static Map<String, Object> fields(String email, String password, String name) {
        return Map.of("email", email, "password", password, "displayName", name);
    }

    private Answer register(String email, String password, String name, String... headers) {
        return send(fields(email, password, name), headers);
    }

    private Answer send(Map<String, Object> fields, String... headers) {
        var all = Stream.concat(Stream.of("Content-Type", "application/json"), Stream.of(headers))
                .toArray(String[]::new);
        return post(JsonMapper.shared().writeValueAsString(fields), all);
    }

    private Answer post(String body, String... headers) {
        return OpenApiContract.check(HttpMethod.POST, PATH, api.post(PATH, body, headers));
    }
}
