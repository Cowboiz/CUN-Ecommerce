package com.cun.fixture.modules.internalaccess.catalog.internal;

import com.cun.fixture.modules.internalaccess.catalog.CatalogApi;

/** The same class as in the valid example. */
public class ProductRepository implements CatalogApi {

    @Override
    public String nameOf(long productId) {
        return "product " + productId;
    }
}
