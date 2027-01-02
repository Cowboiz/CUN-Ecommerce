package com.cun.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.MountableFile;
import org.yaml.snakeyaml.Yaml;

/**
 * The PostgreSQL of the current test run. By default it starts one container for the whole run, with the image, settings and
 * role script of the infrastructure folder, new passwords, a free port and no volume that outlives it. With
 * {@code -Dcun.test.database=provided} (Maven profile "database") it uses the database that scripts/test-database.ps1 has
 * prepared, and never starts one.
 *
 * <p>This class only says where the database is. {@link TestDatabaseGuard} still asks every connection whether it leads to
 * the database with the mark of this run.
 */
public final class TestDatabase {

    private static final Path INFRASTRUCTURE = Path.of("../infrastructure");
    private static final int PORT = 5432;
    private static final Pattern WRITE = Pattern.compile("LOG:  (statement|execute [^:]*): ");

    private static TestDatabase current;

    private final Map<String, String> settings;
    /** Null when the script provides the database. */
    private final GenericContainer<?> container;
    /** Each check of the control database writes to it once. */
    private int checks;

    private TestDatabase(Map<String, String> settings, GenericContainer<?> container) {
        this.settings = Map.copyOf(settings);
        this.container = container;
    }

    /** For {@code @DynamicPropertySource}. These values win over the environment variables of the developer. */
    public static void register(DynamicPropertyRegistry registry) {
        settings().forEach((name, value) -> registry.add(name, () -> value));
    }

    /** Host, port, passwords of the two application roles, and the identifier of this run. Not the administrator. */
    public static Map<String, String> settings() {
        return current().settings;
    }

    /**
     * Fails if anything has written to the control database, also if it was undone or refused. Ends with one harmless write
     * of its own: exactly this one must appear, which shows that the log works. The script does the same for its database.
     */
    public static void assertControlDatabaseIsUntouched() throws Exception {
        var database = current();
        if (database.container == null) {
            return;
        }
        var before = database.writesToControl();
        database.administrator("control", "COMMENT ON SCHEMA cun IS 'checked " + before + "'");
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (database.writesToControl() == before && System.nanoTime() < end) {
            Thread.sleep(50);
        }
        // One write for each check so far, all by this method.
        assertThat(database.administrator("control", "SELECT obj_description('cun'::regnamespace)"))
                .isEqualTo("checked " + before);
        assertThat(database.writesToControl()).isEqualTo(before + 1);
        assertThat(before).as("writes by tests").isEqualTo(database.checks++);
        assertThat(database.administrator("control", """
                        SELECT (SELECT count(*) || ' ' || sum(id) FROM public.precious) || ' '
                            || (SELECT count(*) FROM pg_class WHERE relnamespace = 'cun'::regnamespace)""")).isEqualTo("100 5050 0");
    }

    /** Everything the server has logged so far. Only for tests tagged "container". */
    public static String serverLog() {
        return current().container.getLogs();
    }

    /** Values in effect in the database of this run. Only for tests tagged "container". */
    public static List<String> serverSettings(String... names) throws Exception {
        var values = new ArrayList<String>();
        for (var name : names) {
            values.add(current().administrator("cun", "SHOW " + name));
        }
        return values;
    }

    /** For tests whose application ran in another process. Only for tests tagged "container". */
    public static void removeAccounts() throws Exception {
        current()
                .administrator(
                        "cun",
                        "TRUNCATE cun.user_account, cun.user_role, cun.password_reset_token, cun.address, cun.shop_history, cun.shop");
    }

    /** Removes one protection of the server for new connections of the application. Only for tests tagged "container". */
    public static void setErrorDetailInServerLog(boolean visible) throws Exception {
        current()
                .administrator(
                        "postgres",
                        "ALTER ROLE cun_app IN DATABASE cun "
                                + (visible ? "SET log_error_verbosity = 'default'" : "RESET log_error_verbosity"));
    }

    private static synchronized TestDatabase current() {
        if (current == null) {
            var mode = System.getProperty("cun.test.database", "container");
            current = switch (mode) {
                case "container" -> start();
                case "provided" -> provided();
                default ->
                    throw new IllegalStateException("cun.test.database must be container or provided, not " + mode);
            };
        }
        return current;
    }

    /** Incomplete settings are not completed here: the guard refuses them, and the script tests that. */
    private static TestDatabase provided() {
        var settings = new HashMap<String, String>();
        for (var name : List.of(
                "CUN_DB_HOST",
                "CUN_DB_PORT",
                "CUN_DB_APP_PASSWORD",
                "CUN_DB_MIGRATION_PASSWORD",
                TestDatabaseGuard.VARIABLE)) {
            var value = System.getenv(name);
            if (value != null) {
                settings.put(name, value);
            }
        }
        return new TestDatabase(settings, null);
    }

    private static TestDatabase start() {
        var service = databaseService();
        var admin = secret();
        var migration = secret();
        var app = secret();
        @SuppressWarnings("resource") // Testcontainers removes it when this process ends, also after a crash.
        var container = new GenericContainer<>((String) service.get("image"))
                .withEnv(texts(service.get("environment")))
                .withCopyToContainer(Transferable.of(admin), "/run/secrets/db_admin_password")
                .withCopyToContainer(Transferable.of(migration), "/run/secrets/db_migration_password")
                .withCopyToContainer(Transferable.of(app), "/run/secrets/db_app_password")
                .withCopyFileToContainer(script("start.sh"), "/cun/start.sh")
                .withCopyFileToContainer(script("create-roles.sh"), "/docker-entrypoint-initdb.d/create-roles.sh")
                .withCreateContainerCmdModifier(command -> {
                    command.withEntrypoint(((List<?>) service.get("entrypoint"))
                            .stream().map(Object::toString).toList());
                    command.getHostConfig().withMemory(512L * 1024 * 1024);
                })
                .withExposedPorts(PORT)
                // The health check of the Compose file: logs in as the application, after the roles exist.
                .waitingFor(Wait.forSuccessfulCommand("bash /cun/start.sh health")
                        .withStartupTimeout(Duration.ofMinutes(2)));
        container.start();

        // The mark goes in through this container, never through an address.
        var identifier = secret();
        var settings = Map.of(
                "CUN_DB_HOST",
                container.getHost(),
                "CUN_DB_PORT",
                container.getMappedPort(PORT).toString(),
                "CUN_DB_APP_PASSWORD",
                app,
                "CUN_DB_MIGRATION_PASSWORD",
                migration,
                TestDatabaseGuard.VARIABLE,
                identifier);
        var database = new TestDatabase(settings, container);
        try {
            database.administrator("postgres", "CREATE DATABASE control");
            database.administrator("control", Files.readString(Path.of("src/test/resources/control-database.sql")));
            database.administrator("postgres", "ALTER DATABASE control SET log_statement = 'mod'");
            database.administrator("cun", "COMMENT ON DATABASE cun IS 'cun-test:" + identifier + "'");
        } catch (IOException | InterruptedException error) {
            throw new IllegalStateException("The test database could not be prepared", error);
        }
        return database;
    }

    /** The service "db" of the Compose file, so that image and settings exist only once. */
    private static Map<?, ?> databaseService() {
        try (var file = Files.newBufferedReader(INFRASTRUCTURE.resolve("database.yaml"))) {
            Map<String, Map<String, Map<?, ?>>> compose = new Yaml().load(file);
            return compose.get("services").get("db");
        } catch (IOException error) {
            throw new IllegalStateException("The tests need the folder infrastructure next to backend", error);
        }
    }

    private static Map<String, String> texts(Object values) {
        var texts = new HashMap<String, String>();
        ((Map<?, ?>) values).forEach((name, value) -> texts.put(name.toString(), value.toString()));
        return texts;
    }

    private static MountableFile script(String name) {
        return MountableFile.forHostPath(INFRASTRUCTURE.resolve("postgres").resolve(name));
    }

    private static String secret() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private String administrator(String database, String sql) throws IOException, InterruptedException {
        var command = "PGPASSWORD=$(cat /run/secrets/db_admin_password)"
                + " psql -v ON_ERROR_STOP=1 -h 127.0.0.1 -U cun_admin -d \"$1\" -qAtc \"$2\"";
        var result = container.execInContainer("bash", "-c", command, "_", database, sql);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException(result.getStderr());
        }
        return result.getStdout().trim();
    }

    private long writesToControl() {
        return WRITE.matcher(container.getLogs()).results().count();
    }
}
