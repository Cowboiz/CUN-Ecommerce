package com.cun.fixture.modules.cycle.inventory.internal;

import com.cun.fixture.modules.cycle.catalog.CatalogApi;

class StockReport {

    String line(CatalogApi catalog, long productId) {
        return catalog.nameOf(productId);
    }
}
