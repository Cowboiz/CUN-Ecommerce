package com.cun.ecommerce.audit;

import java.util.Objects;
import java.util.UUID;

/** Who did it. */
public sealed interface AuditActor {

    record Account(UUID id) implements AuditActor {
        public Account {
            Objects.requireNonNull(id);
        }
    }

    /** Somebody with access to the server, through a command and without an account. */
    record Command() implements AuditActor {}
}
