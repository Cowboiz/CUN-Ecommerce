package com.cun.ecommerce.catalog.internal;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.identity.IdentityApi;

/** For ModuleArchitectureTests: what catalog may do. */
class UsesIdentityApi {

    void decide(IdentityApi identity, CurrentUser admin) {
        identity.requireAdmin(admin);
    }
}
