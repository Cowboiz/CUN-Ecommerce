package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cun.ecommerce.config.EndpointRule.Access;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.function.support.RouterFunctionMapping;
import org.springframework.web.servlet.handler.AbstractUrlHandlerMapping;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import org.springframework.web.util.pattern.PathPatternParser;

/** Every endpoint of the application has a decision about access, and every decision has an endpoint (ID-09). */
@SpringBootTest
@ActiveProfiles("nodb")
class EndpointRulesTests {

    /** Closed on purpose. Everything here needs a reason. */
    private static final Set<String> DENIED = Set.of(
            // Only the container forwards to it.
            "any /error",
            // Parts of the health status. Only the whole is public.
            "GET /api/actuator/health/**");

    @Autowired
    ApplicationContext application;

    @Test
    void everyEndpointHasExactlyOneRule() {
        var endpoints = application.getBeansOfType(RequestMappingInfoHandlerMapping.class).values().stream()
                .flatMap(mapping -> endpoints(mapping.getHandlerMethods().keySet()).stream())
                .toList();

        // Not vacuous: controllers of a module, of the error page and of Actuator are really seen.
        assertThat(endpoints).contains("POST /api/v1/auth/login", "any /error", "GET /api/actuator/health");
        assertThat(problems(endpoints, EndpointRules.ALL, DENIED)).isEmpty();
    }

    /** Only the mappings above have endpoints of CUN. Another kind would escape the comparison. */
    @Test
    void noEndpointIsRegisteredInAnotherWay() {
        for (var mapping : application.getBeansOfType(HandlerMapping.class).values()) {
            switch (mapping) {
                case RequestMappingInfoHandlerMapping checked -> {}
                case RouterFunctionMapping functions ->
                    assertThat(functions.getRouterFunction()).isNull();
                // Static files of Spring Boot, which have no rule and are denied.
                case AbstractUrlHandlerMapping files ->
                    assertThat(files.getHandlerMap().keySet()).isSubsetOf("/**", "/webjars/**");
                default ->
                    assertThat(mapping.getClass().getName())
                            .isEqualTo("org.springframework.boot.webmvc.autoconfigure.WelcomePageHandlerMapping");
            }
        }
    }

    @Test
    void comparisonFindsEveryKindOfMistake() {
        var endpoints = endpoints(List.of(
                RequestMappingInfo.paths("/orders/{id}")
                        .methods(RequestMethod.GET, RequestMethod.DELETE)
                        .options(options())
                        .build(),
                RequestMappingInfo.paths("/every-method").options(options()).build(),
                // Two controller methods each. A rule cannot tell them apart.
                RequestMappingInfo.paths("/twin")
                        .methods(RequestMethod.POST)
                        .consumes("text/csv")
                        .options(options())
                        .build(),
                RequestMappingInfo.paths("/twin")
                        .methods(RequestMethod.POST)
                        .consumes("application/json")
                        .options(options())
                        .build(),
                RequestMappingInfo.paths("/half").options(options()).build(),
                RequestMappingInfo.paths("/half")
                        .methods(RequestMethod.GET)
                        .params("full")
                        .options(options())
                        .build()));
        assertThat(endpoints)
                .containsExactlyInAnyOrder(
                        "GET /orders/{id}",
                        "DELETE /orders/{id}",
                        "any /every-method",
                        "POST /twin",
                        "POST /twin",
                        "any /half",
                        "GET /half");

        var rules = List.of(
                new EndpointRule(HttpMethod.GET, "/orders/{id}", Access.LOGIN),
                new EndpointRule(HttpMethod.GET, "/orders/{id}", Access.PUBLIC),
                new EndpointRule(HttpMethod.GET, "/not-there", Access.ADMIN),
                new EndpointRule(HttpMethod.POST, "/twin", Access.PUBLIC),
                new EndpointRule(HttpMethod.GET, "/half", Access.PUBLIC));

        assertThat(problems(endpoints, rules, Set.of("GET /gone")))
                .containsExactly(
                        "No endpoint any more: GET /gone",
                        "No endpoint: GET /not-there",
                        "No rule: DELETE /orders/{id}",
                        "No rule: any /every-method",
                        "No rule: any /half",
                        "Two handlers: GET /half",
                        "Two handlers: POST /twin",
                        "Two rules: GET /orders/{id}");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/**",
                "/api/v1/admin/**",
                "/api/v1/shops/*",
                "/api/{*rest}",
                "/api/v1/shops/?",
                "/api/v1/shop?",
                "api/v1/shops",
                ""
            })
    void ruleForMoreThanOneEndpointIsRefused(String path) {
        assertThatThrownBy(() -> new EndpointRule(HttpMethod.GET, path, Access.ADMIN))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static RequestMappingInfo.BuilderConfiguration options() {
        var options = new RequestMappingInfo.BuilderConfiguration();
        options.setPatternParser(new PathPatternParser());
        return options;
    }

    private static List<String> endpoints(Collection<RequestMappingInfo> mappings) {
        var endpoints = new ArrayList<String>();
        for (var mapping : mappings) {
            for (var path : mapping.getPatternValues()) {
                var methods = mapping.getMethodsCondition().getMethods();
                if (methods.isEmpty()) {
                    endpoints.add("any " + path);
                }
                methods.forEach(method -> endpoints.add(method + " " + path));
            }
        }
        return endpoints;
    }

    private static Set<String> problems(Collection<String> endpoints, List<EndpointRule> rules, Set<String> denied) {
        var problems = new TreeSet<String>();
        var listed = new TreeSet<String>();
        for (var rule : rules) {
            var endpoint = rule.method() + " " + rule.path();
            if (!listed.add(endpoint)) {
                problems.add("Two rules: " + endpoint);
            }
            if (!endpoints.contains(endpoint)) {
                problems.add("No endpoint: " + endpoint);
            }
        }
        for (var endpoint : endpoints) {
            var any = "any" + endpoint.substring(endpoint.indexOf(' '));
            if (Collections.frequency(endpoints, endpoint) > 1 || !endpoint.equals(any) && endpoints.contains(any)) {
                problems.add("Two handlers: " + endpoint);
            }
        }
        denied.stream()
                .filter(endpoint -> !endpoints.contains(endpoint))
                .forEach(endpoint -> problems.add("No endpoint any more: " + endpoint));
        endpoints.stream()
                .filter(endpoint -> !listed.contains(endpoint) && !denied.contains(endpoint))
                .forEach(endpoint -> problems.add("No rule: " + endpoint));
        return problems;
    }
}
