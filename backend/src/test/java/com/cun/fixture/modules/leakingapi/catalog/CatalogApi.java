package com.cun.fixture.modules.leakingapi.catalog;

import com.cun.fixture.modules.leakingapi.catalog.internal.Product;
import java.util.List;

/** Returns the internal class instead of a public record such as ProductSnapshot. */
public interface CatalogApi {

    List<Product> all();
}
