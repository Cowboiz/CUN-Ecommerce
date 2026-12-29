package com.cun.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Runs a main class in its own JVM, for tests of things that exist once per process. */
public final class SeparateProcess {

    private SeparateProcess() {}

    /** Returns everything the program has printed. Fails if it does not end successfully within a minute. */
    public static String outputOf(Class<?> main, Path workingDirectory, String... arguments) throws Exception {
        return outputOf(main, workingDirectory, Map.of(), arguments);
    }

    public static String outputOf(
            Class<?> main, Path workingDirectory, Map<String, String> variables, String... arguments) throws Exception {
        return outputOf(0, main, workingDirectory, variables, arguments);
    }

    /** @param exitCode what the program must end with */
    public static String outputOf(
            int exitCode, Class<?> main, Path workingDirectory, Map<String, String> variables, String... arguments)
            throws Exception {
        var output = workingDirectory.resolve("output.txt");
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var builder = new ProcessBuilder(Stream.concat(Stream.of(java, main.getName()), Stream.of(arguments))
                        .toList())
                .directory(workingDirectory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile());
        // The settings of the developer have no influence.
        builder.environment()
                .keySet()
                .removeIf(
                        name -> List.of("CUN_", "SPRING_", "LOGGING_").stream().anyMatch(name::startsWith));
        builder.environment().putAll(variables);
        builder.environment().put("CLASSPATH", System.getProperty("java.class.path"));
        var process = builder.start();
        try {
            assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
        } finally {
            process.destroyForcibly();
        }
        var text = Files.readString(output);
        assertThat(process.exitValue()).as(Canaries.mask(text)).isEqualTo(exitCode);
        return text;
    }
}
