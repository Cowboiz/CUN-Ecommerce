package com.cun.fixture.modules.internalaccess.cart.internal;

import com.cun.fixture.modules.internalaccess.catalog.internal.ProductRepository;

/** May depend on catalog, but takes a shortcut to its internal class. Java allows this. */
class CartService {

    String describe(long productId) {
        return new ProductRepository().nameOf(productId);
    }
}
