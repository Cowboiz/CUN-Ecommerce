package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

/**
 * The module boundaries of ARCHITECTURE.md, checked on compiled classes without starting Spring or a database. The
 * examples in com.cun.fixture.modules prove that each kind of violation is found, also while few real modules exist.
 */
class ModuleArchitectureTests {

    private static final ModuleRules RULES = ModuleRules.fromDocument();

    @Test
    void applicationFollowsTheRules() {
        var modules = ApplicationModules.of(CunApplication.class);

        assertThat(RULES.violations(modules)).isEmpty();
        // Not vacuous: the modules and the dependency that exist are really seen.
        assertThat(modules.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
                .contains("audit", "common", "config", "identity", "seller");
        assertThat(modules.getModuleByName("seller")
                        .orElseThrow()
                        .getDirectDependencies(modules)
                        .uniqueModules())
                .containsExactlyInAnyOrder(
                        modules.getModuleByName("common").orElseThrow(),
                        modules.getModuleByName("identity").orElseThrow());
        assertThat(modules.getModuleByName("config")
                        .orElseThrow()
                        .getDirectDependencies(modules)
                        .uniqueModules())
                .containsExactly(modules.getModuleByName("common").orElseThrow());
        // It records actions of all others, so it must not know any of them.
        assertThat(modules.getModuleByName("audit")
                        .orElseThrow()
                        .getDirectDependencies(modules)
                        .uniqueModules())
                .containsExactly(modules.getModuleByName("common").orElseThrow());
    }

    /** A class next to CunApplication belongs to no module, so no rule would cover it. */
    @Test
    void everyClassBelongsToAModule() {
        var base = CunApplication.class.getPackageName();

        assertThat(new ClassFileImporter()
                        .withImportOption(new ImportOption.DoNotIncludeTests())
                        .importPackages(base))
                .filteredOn(type -> type.getPackageName().equals(base))
                .extracting(type -> type.getName())
                .containsExactly(CunApplication.class.getName());
    }

    @Test
    void designHasElevenModulesAndNoCycle() {
        assertThat(RULES.allowed())
                .containsOnlyKeys(
                        "audit",
                        "cart",
                        "catalog",
                        "common",
                        "config",
                        "identity",
                        "inventory",
                        "order",
                        "payment",
                        "seller",
                        "settlement")
                .containsEntry("common", Set.of())
                .containsEntry("payment", Set.of("audit", "common"));
        assertThat(RULES.cycles()).isEmpty();
    }

    @Test
    void publicApiOfAnAllowedModuleMayBeUsed() {
        var modules = example("valid");

        assertThat(RULES.violations(modules)).isEmpty();
        assertThat(modules.getModuleByName("cart").orElseThrow().getDirectDependencies(modules).stream())
                .isNotEmpty()
                .allSatisfy(it -> assertThat(it.getTargetType().getSimpleName()).isEqualTo("CatalogApi"));
    }

    @Test
    void internalClassOfAnAllowedModuleMustNotBeUsed() {
        assertThat(RULES.violations(example("internalaccess")))
                .isNotEmpty()
                .allSatisfy(violation -> assertThat(violation)
                        .contains(
                                "Module 'cart' depends on non-exposed type",
                                "internalaccess.catalog.internal.ProductRepository within module 'catalog'"));
    }

    @Test
    void cycleIsFoundEvenIfTheTableAllowedBothDirections() {
        var careless = new ModuleRules(Map.of("catalog", Set.of("inventory"), "inventory", Set.of("catalog")));

        assertThat(careless.cycles()).containsExactlyInAnyOrder("catalog", "inventory");
        assertThat(careless.violations(example("cycle")))
                .singleElement()
                .asString()
                .contains("Cycle detected", "Slice catalog", "Slice inventory");
    }

    /** Spring Modulith alone accepts this. */
    @Test
    void publicApiOfAForbiddenModuleMustNotBeUsed() {
        var modules = example("forbidden");

        assertThat(modules.detectViolations().getMessages()).isEmpty();
        assertThat(RULES.violations(modules))
                .isNotEmpty()
                .allSatisfy(violation -> assertThat(violation)
                        .startsWith("Module 'payment' must not depend on module 'order'")
                        .contains("PaymentResultHandler", "OrderApi"));
    }

    /** Spring Modulith alone accepts this too, even if another module calls the method. */
    @Test
    void publicApiMustNotExposeAnInternalClass() {
        var modules = example("leakingapi");

        assertThat(modules.detectViolations().getMessages()).isEmpty();
        assertThat(RULES.violations(modules))
                .singleElement()
                .asString()
                .contains(
                        "Public API of module 'catalog' exposes an internal type",
                        "CatalogApi.all()",
                        "internal.Product");
    }

    @Test
    void moduleOutsideTheTableIsRefused() {
        var withoutCart = new ModuleRules(Map.of("catalog", Set.of()));

        assertThat(withoutCart.violations(example("valid")))
                .containsExactly("Module 'cart' is not in the table of docs/ARCHITECTURE.md");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "| `cart` | Cart lines | catalogue |",
                "| `cart` | Cart lines | everything |",
                "| `cart` | Cart lines | — |\n| `cart` | Cart lines | — |"
            })
    void unclearTableIsRefused(String rows) {
        assertThatThrownBy(() -> ModuleRules.parse("| `catalog` | Products | — |\n" + rows))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'cart'");
    }

    /** MO-01: the real identity, and two classes of a catalog that exists only here. */
    @Test
    void catalogMayUseThePublicApiOfIdentityOnly() {
        var modules = ApplicationModules.of(
                "com.cun.ecommerce",
                location ->
                        location.contains("/classes/") || location.contains("/com/cun/ecommerce/catalog/internal/"));

        assertThat(RULES.violations(modules))
                .isNotEmpty()
                .allSatisfy(violation -> assertThat(violation)
                        .contains(
                                "Module 'catalog' depends on non-exposed type",
                                "TakesShortcutToIdentity",
                                "identity.internal.persistence.UserAccountRepository"));

        // Without the line in the table, the public API is refused too.
        var before = new TreeMap<>(RULES.allowed());
        before.put("catalog", Set.of("audit", "common", "seller"));
        assertThat(new ModuleRules(before).violations(modules))
                .anySatisfy(violation -> assertThat(violation)
                        .startsWith("Module 'catalog' must not depend on module 'identity'")
                        .contains("UsesIdentityApi", "IdentityApi"));
    }

    /** By default Spring Modulith ignores test classes, but the examples are test classes. */
    private static ApplicationModules example(String name) {
        return ApplicationModules.of("com.cun.fixture.modules." + name, location -> true);
    }
}
