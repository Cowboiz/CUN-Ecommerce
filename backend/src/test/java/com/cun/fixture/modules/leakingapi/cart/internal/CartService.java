package com.cun.fixture.modules.leakingapi.cart.internal;

import com.cun.fixture.modules.leakingapi.catalog.CatalogApi;

/** Never names the internal class, so its bytecode has no trace of it. */
class CartService {

    Object describe(CatalogApi catalog) {
        return catalog.all().getFirst();
    }
}
