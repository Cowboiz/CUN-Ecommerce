package com.cun.fixture.modules.cycle.catalog.internal;

import com.cun.fixture.modules.cycle.inventory.InventoryApi;

/** "In stock only" search: the shortcut that ARCHITECTURE.md rules out. */
class ProductSearch {

    boolean visible(InventoryApi inventory, long productId) {
        return inventory.available(productId) > 0;
    }
}
