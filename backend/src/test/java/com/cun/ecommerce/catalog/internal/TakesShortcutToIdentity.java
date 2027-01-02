package com.cun.ecommerce.catalog.internal;

import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import java.util.UUID;

/** For ModuleArchitectureTests: catalog may use identity, but not this. Java allows it. */
class TakesShortcutToIdentity {

    boolean exists(UserAccountRepository accounts, UUID id) {
        return accounts.findById(id).isPresent();
    }
}
