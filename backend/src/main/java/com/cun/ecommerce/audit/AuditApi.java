package com.cun.ecommerce.audit;

/** Records completed business actions for administrators. Technical events, such as a failed login, belong to the log. */
public interface AuditApi {

    /**
     * Adds one entry to the transaction of the caller, so the action and its entry exist together or not at all. Refuses to
     * run without a transaction. If it fails, the transaction can no longer be committed, also if the caller catches the
     * exception.
     *
     * @param actor from the verified login, never from the content of a request
     */
    void append(AuditActor actor, AuditEvent event);
}
