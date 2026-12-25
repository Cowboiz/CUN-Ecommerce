package com.cun.fixture.modules.valid.catalog.internal;

import com.cun.fixture.modules.valid.catalog.CatalogApi;

/** Public for Java, because CatalogApi is in another package. Still private for other modules. */
public class ProductRepository implements CatalogApi {

    @Override
    public String nameOf(long productId) {
        return "product " + productId;
    }
}
