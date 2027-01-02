package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.identity.internal.application.LoginService;
import com.cun.ecommerce.identity.internal.application.PasswordHasher;
import com.cun.ecommerce.identity.internal.application.ProfileService;
import com.cun.ecommerce.identity.internal.persistence.AttemptCounter;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.TestDatabase;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.serializer.support.DeserializingConverter;
import org.springframework.core.serializer.support.SerializingConverter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.json.JsonMapper;

/** One application for all tests of login and sessions, with the settings of production: no profile, so secure cookies. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "cun.identity.password-hashing.max-wait=60s")
public abstract class LoginTestBase {

    protected static final String EMAIL = "an@example.test";
    protected static final String PASSWORD = "violet-kettle-on-a-boat";
    /** The lowest cost, because most tests are not about the calculation. */
    protected static final String HASH = hash(PASSWORD);

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcTemplate sql;

    @Autowired
    protected Flyway flyway;

    @Autowired
    protected AttemptCounter counter;

    @MockitoSpyBean
    protected PasswordHasher passwords;

    @MockitoSpyBean
    protected LoginService logins;

    /** Runs normally, unless a test stops it between the commit and the new session. */
    @MockitoSpyBean
    protected ProfileService profile;

    protected JdbcTemplate owner;
    protected UUID account;
    protected Browser browser;

    @DynamicPropertySource
    protected static void databaseOfThisRun(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @BeforeEach
    protected void oneAccount() {
        owner = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        empty(owner);
        account = account(EMAIL, HASH);
        browser = new Browser(port);
    }

    @AfterAll
    protected static void cleanUp(@Autowired Flyway flyway) throws Exception {
        empty(new JdbcTemplate(flyway.getConfiguration().getDataSource()));
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    private static void empty(JdbcTemplate owner) {
        owner.execute(
                "TRUNCATE user_account, user_role, password_reset_token, address, shop_history, shop, auth_throttle, spring_session, spring_session_attributes");
    }

    protected static String hash(String password) {
        return "{bcrypt}" + new BCryptPasswordEncoder(4).encode(password);
    }

    protected UUID account(String email, String hash) {
        var id = sql.queryForObject(
                "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (uuidv7(), ?, ?, 'An') RETURNING id",
                UUID.class,
                email,
                hash);
        sql.update("INSERT INTO user_role (user_id, role) VALUES (?, 'CUSTOMER')", id);
        return id;
    }

    /** As a password reset will do it (V1 and V2 in M2_PLAN.md). */
    protected void changePassword(String hash) {
        assertThat(sql.update(
                        "UPDATE user_account SET password_hash = ?, security_version = security_version + 1 WHERE id = ?",
                        hash,
                        account))
                .isEqualTo(1);
    }

    /** As the frontend: asks for a token first if there is none. */
    protected static Answer send(Browser browser, HttpMethod method, String path, Object body) {
        if (browser.token() == null) {
            browser.me();
        }
        return browser.send(
                method, path, body == null ? null : JsonMapper.shared().writeValueAsString(body));
    }

    protected void setStatus(String status) {
        sql.update("UPDATE user_account SET status = ? WHERE id = ?", status, account);
    }

    protected int sessions() {
        return sql.queryForObject("SELECT count(*) FROM spring_session", Integer.class);
    }

    protected Object sessionValue(String name) {
        return new DeserializingConverter()
                .convert(sql.queryForObject(
                        "SELECT attribute_bytes FROM spring_session_attributes WHERE attribute_name = ?",
                        byte[].class,
                        name));
    }

    protected void setSessionValue(String name, Object value) {
        assertThat(owner.update(
                        "UPDATE spring_session_attributes SET attribute_bytes = ? WHERE attribute_name = ?",
                        new SerializingConverter().convert(value),
                        name))
                .isEqualTo(1);
    }

    /** Scope and number, in this order. */
    protected List<String> attempts() {
        return sql.queryForList(
                "SELECT scope || ' ' || attempts FROM auth_throttle ORDER BY scope, attempts", String.class);
    }

    protected static void assertLoggedIn(Answer answer) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        assertThat(answer.json()).containsOnlyKeys("id", "email", "displayName", "roles");
    }

    protected static void assertRefused(Answer answer, int status, String code) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(status);
        assertThat(answer.json()).containsEntry("code", code).containsEntry("requestId", answer.requestId());
    }

    /** The Set-Cookie headers with "ID" instead of session IDs and tokens, so that no failure prints one. */
    protected static List<String> cookiesOf(Answer answer) {
        return answer.headers().getOrEmpty(HttpHeaders.SET_COOKIE).stream()
                .map(cookie -> cookie.replaceAll("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}", "ID"))
                .toList();
    }

    /** Without printing the text or the secrets. */
    protected static void assertHidden(CharSequence text, String... secrets) {
        for (int i = 0; i < secrets.length; i++) {
            assertThat(secrets[i]).as("secret %d exists", i).isNotNull();
            assertThat(text.toString().contains(secrets[i]))
                    .as("secret %d is visible", i)
                    .isFalse();
        }
    }

    /** Without printing the values. */
    protected static void assertDifferent(String first, String second) {
        assertThat(first != null && second != null).as("both exist").isTrue();
        assertThat(first.equals(second)).as("same value").isFalse();
    }

    protected interface Numbered<T> {
        T run(int number) throws Exception;
    }

    /** All start together. */
    protected static <T> List<T> parallel(int size, Numbered<T> action) throws Exception {
        var start = new CyclicBarrier(size);
        try (var threads = Executors.newFixedThreadPool(size)) {
            var tasks = IntStream.range(0, size)
                    .<Callable<T>>mapToObj(number -> () -> {
                        start.await(30, TimeUnit.SECONDS);
                        return action.run(number);
                    })
                    .toList();
            var results = new ArrayList<T>();
            for (var result : threads.invokeAll(tasks)) {
                results.add(result.get());
            }
            return results;
        }
    }
}
