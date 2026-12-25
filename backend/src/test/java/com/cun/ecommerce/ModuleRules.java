package com.cun.ecommerce;

import com.tngtech.archunit.core.domain.JavaModifier;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Which module may use which. Spring Modulith finds cycles and access to internals, but knows this only from annotations
 * in production code, which ADR-0007 avoids. The rules are read from the table in ARCHITECTURE.md, so there is no second
 * copy that could differ.
 */
record ModuleRules(Map<String, Set<String>> allowed) {

    private static final Path DOCUMENT = Path.of("..", "docs", "ARCHITECTURE.md");
    private static final Pattern ROW = Pattern.compile("\\| `([a-z]+)` \\|.*\\| ([^|]+) \\|");

    /** Every module may use it. The document says so below the table. */
    private static final String SHARED = "common";

    static ModuleRules fromDocument() {
        try {
            return parse(Files.readString(DOCUMENT));
        } catch (IOException e) {
            throw new UncheckedIOException("The module rules are in docs/ARCHITECTURE.md, which these tests need", e);
        }
    }

    /** Refuses everything it does not understand. Otherwise a typing error could allow a dependency. */
    static ModuleRules parse(String document) {
        var cells = new TreeMap<String, String>();
        document.lines().map(ROW::matcher).filter(row -> row.matches()).forEach(row -> {
            if (cells.put(row.group(1), row.group(2)) != null) {
                throw new IllegalArgumentException("Module '%s' is in the table twice".formatted(row.group(1)));
            }
        });
        var allowed = new TreeMap<String, Set<String>>();
        cells.forEach((module, cell) -> {
            var targets = new TreeSet<String>();
            switch (cell) {
                case "—" -> {}
                case "any module's public API" -> targets.addAll(cells.keySet());
                default -> targets.addAll(Arrays.asList(cell.split(", ")));
            }
            if (!cells.keySet().containsAll(targets)) {
                throw new IllegalArgumentException(
                        "Module '%s' may depend on an unknown module: %s".formatted(module, cell));
            }
            if (!module.equals(SHARED)) {
                targets.add(SHARED);
            }
            targets.remove(module);
            allowed.put(module, targets);
        });
        return new ModuleRules(allowed);
    }

    /** All broken rules: cycles and access to internals from Spring Modulith, then the two it does not know. */
    List<String> violations(ApplicationModules modules) {
        var violations = new ArrayList<>(modules.detectViolations().getMessages());
        modules.stream()
                .flatMap(module -> Stream.concat(forbidden(module, modules), leaks(module)))
                .distinct()
                .sorted()
                .forEach(violations::add);
        return violations;
    }

    private Stream<String> forbidden(ApplicationModule module, ApplicationModules modules) {
        var name = module.getIdentifier().toString();
        if (!allowed.containsKey(name)) {
            return Stream.of("Module '%s' is not in the table of docs/ARCHITECTURE.md".formatted(name));
        }
        return module.getDirectDependencies(modules).stream()
                .filter(it -> !allowed.get(name)
                        .contains(it.getTargetModule().getIdentifier().toString()))
                .map(it -> "Module '%s' must not depend on module '%s': %s uses %s"
                        .formatted(
                                name,
                                it.getTargetModule().getIdentifier(),
                                it.getSourceType().getName(),
                                it.getTargetType().getName()));
    }

    /** An entity or repository in a public signature. A caller can pass it on without a visible access to the internals. */
    private static Stream<String> leaks(ApplicationModule module) {
        return module.getBasePackage().stream()
                .filter(module::isExposed)
                .flatMap(type -> type.getMembers().stream())
                .filter(member -> member.getModifiers().contains(JavaModifier.PUBLIC))
                .flatMap(member -> member.getAllInvolvedRawTypes().stream()
                        .filter(type -> module.contains(type) && !module.isExposed(type))
                        .map(type -> "Public API of module '%s' exposes an internal type: %s has %s"
                                .formatted(module.getIdentifier(), member.getFullName(), type.getName())));
    }

    /** Modules that depend on each other in the table itself. Empty when the design has no cycle. */
    Set<String> cycles() {
        var open = new HashSet<>(allowed.keySet());
        while (open.removeIf(module -> allowed.get(module).stream().noneMatch(open::contains))) {}
        return open;
    }
}
