package com.cun.ecommerce.audit;

import com.cun.ecommerce.common.Role;
import java.util.UUID;

/**
 * The complete list of what can be recorded, with exactly the values that are recorded. Only IDs and fixed names: an entry can
 * never be deleted, so personal data, secrets and texts from a request must not get in. AuditEventTests checks the types.
 *
 * <p>A new event also needs a migration for its name.
 */
public sealed interface AuditEvent {

    record PasswordChanged(UUID accountId) implements AuditEvent {}

    /** With a link from an email. */
    record PasswordReset(UUID accountId) implements AuditEvent {}

    record RoleGranted(UUID accountId, Role role) implements AuditEvent {}
}
