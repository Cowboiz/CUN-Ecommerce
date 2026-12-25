package com.cun.fixture.modules.valid.cart.internal;

import com.cun.fixture.modules.valid.catalog.CatalogApi;

class CartService {

    private final CatalogApi catalog;

    CartService(CatalogApi catalog) {
        this.catalog = catalog;
    }

    String describe(long productId) {
        return catalog.nameOf(productId);
    }
}
