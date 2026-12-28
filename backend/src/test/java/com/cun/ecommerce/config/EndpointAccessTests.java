package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.cun.ecommerce.config.EndpointRule.Access;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

/**
 * Endpoints whose paths overlap, some of them without a rule on purpose. Uses the chain of production with rules of this test,
 * without a database: a header says which roles the caller has.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("nodb")
class EndpointAccessTests {

    private static final String PATH = "/api/v1/overlap";
    private static final AtomicReference<String> CALLED = new AtomicReference<>();

    @Autowired
    WebApplicationContext application;

    @LocalServerPort
    int port;

    @BeforeEach
    void nothingCalled() {
        CALLED.set("nothing");
    }

    /** The finding of the review: PUBLIC of /shops/{id} opened /shops/mine, which has no rule. */
    @ParameterizedTest
    @CsvSource({"guest", "CUSTOMER", "ADMIN"})
    void ruleOfAnotherEndpointOpensNothing(String caller) throws Exception {
        for (var forgotten : List.of("/shops/mine", "/shops/a/parts/first", "/shops/a%20b/parts/first")) {
            assertRefused("GET", forgotten, caller);
        }
        // The same with a role: only the rule of the other endpoint asks for it.
        assertRefused("GET", "/orders/all", caller);
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /shops/abc, guest, shop",
        "GET, /shops/mine2, guest, shop",
        "GET, /shops/a%2Fb, guest, nothing",
        "GET, /shops/a/parts/b, guest, part",
        "GET, /shops/new, SELLER, new",
        "GET, /orders/7, ADMIN, order",
        "POST, /shops/abc, SELLER, change"
    })
    void endpointWithARuleWorks(String method, String path, String caller, String called) throws Exception {
        var status = status(method, path, caller);

        assertThat(CALLED).hasValue(called);
        assertThat(status == 200).isEqualTo(!called.equals("nothing"));
    }

    @Test
    void methodsOfOnePathAreSeparate() throws Exception {
        // DELETE has a controller and no rule, HEAD belongs to the controller of GET and has no rule either.
        assertRefused("DELETE", "/shops/abc", "guest");
        assertRefused("DELETE", "/shops/abc", "SELLER");
        assertRefused("HEAD", "/shops/abc", "SELLER");
        assertRefused("OPTIONS", "/shops/abc", "SELLER");
        // The rule for GET is public, the one for POST is not.
        assertRefused("POST", "/shops/abc", "guest");
        assertRefused("POST", "/shops/abc", "CUSTOMER");
        // GET /shops/new needs a seller, and for POST the controller of /shops/{id} is responsible.
        assertRefused("GET", "/shops/new", "guest");
        assertThat(status("POST", "/shops/new", "SELLER")).isEqualTo(200);
        assertThat(CALLED).hasValue("change");
    }

    /**
     * The controller of the public /imports/file takes only CSV, so Spring MVC gives JSON to /imports/{id}, which is for an ADMIN. No
     * order of the rules can see that.
     */
    @Test
    void endpointChosenByMediaTypeIsNotOpenedByThePathOfAnother() throws Exception {
        assertThat(status("POST", "/imports/file", "guest", "Content-Type", "text/csv"))
                .isEqualTo(200);
        assertThat(CALLED).hasValue("file");
        CALLED.set("nothing");

        assertThat(status("POST", "/imports/file", "guest", "Content-Type", "application/json"))
                .isEqualTo(401);
        assertThat(CALLED).hasValue("nothing");
        assertThat(status("POST", "/imports/7", "ADMIN", "Content-Type", "application/json"))
                .isEqualTo(200);
    }

    /** Actuator has a handler mapping of its own. The rule of this test matches its path and is public. */
    @Test
    void endpointOfActuatorIsNotOpenedByAnotherRule() throws Exception {
        var health = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/actuator/health"));
        assertThat(send(health)).isEqualTo(200);
        assertThat(send(health.header("Test-Chain", "yes"))).isEqualTo(401);
    }

    /** Such as a second filter chain that forgets the rules. Even an endpoint with a public rule stays closed then. */
    @Test
    void endpointThatNoRuleWasAppliedToIsRefused() {
        var withoutFilters = MockMvcBuilders.webAppContextSetup(application).build();

        assertThatThrownBy(() -> withoutFilters.perform(get(PATH + "/shops/abc")))
                .hasRootCauseInstanceOf(AccessDeniedException.class);
        assertThat(CALLED).hasValue("nothing");
    }

    /** An endpoint may fail as always: the forward to the error page is not an endpoint of a client. */
    @Test
    void errorPageStillWorks() throws Exception {
        assertThat(status("GET", "/broken", "guest")).isEqualTo(418);
        assertThat(CALLED).hasValue("broken");
    }

    private void assertRefused(String method, String path, String caller) throws Exception {
        CALLED.set("nothing");
        var status = status(method, path, caller);
        assertThat(CALLED).as(method + " " + path + " as " + caller).hasValue("nothing");
        assertThat(status).isEqualTo(caller.equals("guest") ? 401 : 403);
    }

    private int status(String method, String path, String caller, String... headers) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + PATH + path))
                .method(method, HttpRequest.BodyPublishers.noBody())
                // CSRF is not the subject here, so header and cookie agree.
                .header("Cookie", "XSRF-TOKEN=token")
                .header("X-XSRF-TOKEN", "token");
        if (!caller.equals("guest")) {
            request.header("Test-Role", caller);
        }
        if (headers.length > 0) {
            request.headers(headers);
        }
        return send(request);
    }

    private static int send(HttpRequest.Builder request) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), BodyHandlers.discarding()).statusCode();
        }
    }

    @TestConfiguration
    static class Fixture {

        private static final List<EndpointRule> RULES = List.of(
                new EndpointRule(HttpMethod.GET, PATH + "/shops/{id}", Access.PUBLIC),
                new EndpointRule(HttpMethod.POST, PATH + "/shops/{id}", Access.SELLER),
                new EndpointRule(HttpMethod.GET, PATH + "/shops/new", Access.SELLER),
                new EndpointRule(HttpMethod.GET, PATH + "/shops/{id}/parts/{part}", Access.PUBLIC),
                new EndpointRule(HttpMethod.GET, PATH + "/orders/{id}", Access.ADMIN),
                new EndpointRule(HttpMethod.POST, PATH + "/imports/file", Access.PUBLIC),
                new EndpointRule(HttpMethod.POST, PATH + "/imports/{id}", Access.ADMIN),
                new EndpointRule(HttpMethod.GET, PATH + "/broken", Access.PUBLIC),
                new EndpointRule(HttpMethod.GET, "/api/actuator/{part}", Access.PUBLIC));

        @Bean
        @Order(1)
        SecurityFilterChain overlapChain(HttpSecurity http, SecurityProblemHandler problems) throws Exception {
            http.securityMatcher(
                    request -> request.getRequestURI().startsWith(PATH) || request.getHeader("Test-Chain") != null);
            return SecurityConfiguration.build(
                    http, RULES, problems, new RoleOfTheHeader(), CookieCsrfTokenRepository.withHttpOnlyFalse());
        }

        @Bean
        Endpoints overlapEndpoints() {
            return new Endpoints();
        }
    }

    @RestController
    static class Endpoints {

        @GetMapping(PATH + "/shops/{id}")
        void shop(@PathVariable String id) {
            CALLED.set("shop");
        }

        @PostMapping(PATH + "/shops/{id}")
        void change(@PathVariable String id) {
            CALLED.set("change");
        }

        @GetMapping(PATH + "/shops/new")
        void newShop() {
            CALLED.set("new");
        }

        @GetMapping(PATH + "/shops/{id}/parts/{part}")
        void part(@PathVariable String id, @PathVariable String part) {
            CALLED.set("part");
        }

        @GetMapping(PATH + "/orders/{id}")
        void order(@PathVariable String id) {
            CALLED.set("order");
        }

        @PostMapping(path = PATH + "/imports/file", consumes = "text/csv")
        void file() {
            CALLED.set("file");
        }

        @PostMapping(PATH + "/imports/{id}")
        void imported(@PathVariable String id) {
            CALLED.set("imported");
        }

        @GetMapping(PATH + "/broken")
        void broken(HttpServletResponse response) throws IOException {
            CALLED.set("broken");
            response.sendError(418);
        }

        @GetMapping({PATH + "/shops/mine", PATH + "/shops/{id}/parts/first", PATH + "/orders/all"})
        void withoutARule() {
            CALLED.set("without a rule");
        }

        @DeleteMapping(PATH + "/shops/{id}")
        void deleteWithoutARule(@PathVariable String id) {
            CALLED.set("without a rule");
        }
    }

    private static class RoleOfTheHeader implements SecurityContextRepository {

        @Override
        @SuppressWarnings("deprecation")
        public SecurityContext loadContext(HttpRequestResponseHolder exchange) {
            var role = exchange.getRequest().getHeader("Test-Role");
            return role == null
                    ? new SecurityContextImpl()
                    : new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                            "user", null, AuthorityUtils.createAuthorityList("ROLE_" + role)));
        }

        @Override
        public void saveContext(SecurityContext context, HttpServletRequest request, HttpServletResponse response) {}

        @Override
        public boolean containsContext(HttpServletRequest request) {
            return request.getHeader("Test-Role") != null;
        }
    }
}
