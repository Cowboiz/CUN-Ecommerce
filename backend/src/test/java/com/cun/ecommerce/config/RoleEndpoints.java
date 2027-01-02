package com.cun.ecommerce.config;

import com.cun.ecommerce.audit.AuditActor;
import com.cun.ecommerce.audit.AuditApi;
import com.cun.ecommerce.audit.AuditEvent;
import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.config.EndpointRule.Access;
import com.cun.ecommerce.identity.IdentityApi;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints for each kind of access, because production has none for a role yet. They exist only with the profile
 * "role-endpoints" and use the chain of production, built by the same method, with these rules.
 */
@Configuration(proxyBeanMethods = false)
@Profile("role-endpoints")
public class RoleEndpoints {

    public static final String PATH = "/api/v1/test";

    private static final List<EndpointRule> RULES = List.of(
            new EndpointRule(HttpMethod.GET, PATH + "/public", Access.PUBLIC),
            new EndpointRule(HttpMethod.GET, PATH + "/login", Access.LOGIN),
            new EndpointRule(HttpMethod.GET, PATH + "/customer", Access.CUSTOMER),
            new EndpointRule(HttpMethod.GET, PATH + "/seller", Access.SELLER),
            new EndpointRule(HttpMethod.GET, PATH + "/admin", Access.ADMIN),
            new EndpointRule(HttpMethod.POST, PATH + "/admin/name", Access.ADMIN),
            new EndpointRule(HttpMethod.POST, PATH + "/seller/work", Access.SELLER),
            // The general one first, on purpose.
            new EndpointRule(HttpMethod.GET, PATH + "/shops/{id}", Access.PUBLIC),
            new EndpointRule(HttpMethod.GET, PATH + "/shops/mine", Access.SELLER));

    @Bean
    @Order(1)
    SecurityFilterChain roleChain(
            HttpSecurity http,
            SecurityProblemHandler problems,
            SecurityContextRepository sessions,
            CsrfTokenRepository csrfTokens)
            throws Exception {
        return SecurityConfiguration.build(http.securityMatcher(PATH + "/**"), RULES, problems, sessions, csrfTokens);
    }

    @RestController
    @Profile("role-endpoints")
    public static class Endpoints {

        private final AtomicInteger calls = new AtomicInteger();

        private final JdbcClient sql;
        private final AuditApi audit;
        private final IdentityApi identity;

        Endpoints(JdbcClient sql, AuditApi audit, IdentityApi identity) {
            this.identity = identity;
            this.sql = sql;
            this.audit = audit;
        }

        /** How often a request came through to a controller. A method, because a proxy has no fields. */
        public AtomicInteger calls() {
            return calls;
        }

        @GetMapping({
            PATH + "/public",
            PATH + "/login",
            PATH + "/customer",
            PATH + "/seller",
            PATH + "/admin",
            PATH + "/shops/mine",
            // Without a rule.
            PATH + "/forgotten"
        })
        public int call() {
            return calls.incrementAndGet();
        }

        @GetMapping(PATH + "/shops/{id}")
        public int shop(@PathVariable String id) {
            return calls.incrementAndGet();
        }

        /** As a module such as seller or catalog will do it: the check is the first statement of the transaction. */
        @PostMapping(PATH + "/seller/work")
        @Transactional
        public void work(CurrentUser user) {
            identity.requireSeller(user);
            audit.append(new AuditActor.Account(user.accountId()), new AuditEvent.PasswordChanged(user.accountId()));
        }

        /** Stands for any action that is audited. The kind of event does not matter here. */
        @PostMapping(PATH + "/admin/name")
        @Transactional
        public void changeName(@RequestBody String name, Authentication user) {
            calls.incrementAndGet();
            var id = UUID.fromString(user.getName());
            sql.sql("UPDATE user_account SET display_name = :name WHERE id = :id")
                    .param("name", name)
                    .param("id", id)
                    .update();
            audit.append(new AuditActor.Account(id), new AuditEvent.PasswordChanged(id));
        }
    }
}
