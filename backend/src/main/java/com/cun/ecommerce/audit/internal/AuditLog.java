package com.cun.ecommerce.audit.internal;

import com.cun.ecommerce.audit.AuditActor;
import com.cun.ecommerce.audit.AuditApi;
import com.cun.ecommerce.audit.AuditEvent;
import com.cun.ecommerce.audit.AuditEvent.PasswordChanged;
import com.cun.ecommerce.audit.AuditEvent.PasswordReset;
import com.cun.ecommerce.audit.AuditEvent.RoleGranted;
import com.cun.ecommerce.common.RequestIdFilter;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** The only class that writes the table audit_log. */
@Service
class AuditLog implements AuditApi {

    private static final String ACCOUNT = "ACCOUNT";

    private final JdbcClient sql;
    private final JsonMapper json;

    AuditLog(JdbcClient sql, JsonMapper json) {
        this.sql = sql;
        this.json = json;
    }

    private record Entry(String action, String targetType, UUID targetId, Map<String, String> details) {}

    /** MANDATORY: REQUIRED would start an own transaction for a forgotten one, and REQUIRES_NEW would keep entries of undone actions. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(AuditActor actor, AuditEvent event) {
        var entry = entry(event);
        sql.sql("""
                        INSERT INTO audit_log (actor_type, actor_id, action, target_type, target_id, details, correlation_id)
                        VALUES (:actorType, :actorId, :action, :targetType, :targetId, CAST(:details AS jsonb), :correlationId)""")
                .param(
                        "actorType",
                        switch (actor) {
                            case AuditActor.Account account -> ACCOUNT;
                            case AuditActor.Command command -> "COMMAND";
                        })
                .param("actorId", actor instanceof AuditActor.Account account ? account.id() : null)
                .param("action", entry.action())
                .param("targetType", entry.targetType())
                .param("targetId", entry.targetId())
                .param("details", json.writeValueAsString(entry.details()))
                .param("correlationId", RequestIdFilter.currentCorrelationId())
                .update();
    }

    /** Names each value that is stored. Without a default case, so a new event does not compile until it is here. */
    private static Entry entry(AuditEvent event) {
        return switch (event) {
            case PasswordChanged it -> new Entry("PASSWORD_CHANGED", ACCOUNT, it.accountId(), Map.of());
            case PasswordReset it -> new Entry("PASSWORD_RESET", ACCOUNT, it.accountId(), Map.of());
            case RoleGranted it ->
                new Entry(
                        "ROLE_GRANTED",
                        ACCOUNT,
                        it.accountId(),
                        Map.of("role", it.role().name()));
        };
    }
}
