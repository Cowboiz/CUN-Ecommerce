package com.cun.ecommerce.seller.internal.application;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.identity.IdentityApi;
import com.cun.ecommerce.seller.internal.domain.Shop;
import com.cun.ecommerce.seller.internal.domain.ShopStatus;
import com.cun.ecommerce.seller.internal.domain.Slug;
import com.cun.ecommerce.seller.internal.persistence.Shops;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The shop of one account, as its owner uses it. Applying gives no right to sell: only an admin does that. */
@Service
public class OwnShopService {

    /** The plain slug and five random ones. More than one try with an ending is already very unlikely. */
    static final int SLUG_ATTEMPTS = 6;

    private final IdentityApi identity;
    private final Shops shops;
    private final Supplier<String> endings;

    @Autowired
    OwnShopService(IdentityApi identity, Shops shops) {
        this(identity, shops, Slug::randomEnding);
    }

    OwnShopService(IdentityApi identity, Shops shops, Supplier<String> endings) {
        this.identity = identity;
        this.shops = shops;
        this.endings = endings;
    }

    public Shop of(UUID owner) {
        return shops.of(owner).orElseThrow(ShopNotFoundException::new);
    }

    /** The first application, or another one after a rejection. Order of locks: account, shop. */
    @Transactional
    public Shop apply(CurrentUser user, String name, String description) {
        identity.requireCustomer(user);
        var owner = user.accountId();
        var before = shops.lock(owner).map(Shop::status).orElse(null);
        if (before != null && before != ShopStatus.REJECTED) {
            throw new ShopExistsException();
        }
        var shop = before == null ? add(owner, name, description) : shops.applyAgain(owner, name, description);
        shops.recordApplication(shop, before, owner);
        return shop;
    }

    private Shop add(UUID owner, String name, String description) {
        var slug = Slug.of(name);
        for (int attempt = 0; attempt < SLUG_ATTEMPTS; attempt++) {
            var plain = attempt == 0 && !slug.isEmpty();
            var added = shops.add(owner, plain ? slug : Slug.withEnding(slug, endings.get()), name, description);
            if (added.isPresent()) {
                return added.get();
            }
            // The lock above found no row, so it could not stop another application of the same account.
            if (shops.of(owner).isPresent()) {
                throw new ShopExistsException();
            }
        }
        throw new IllegalStateException("No free slug after " + SLUG_ATTEMPTS + " attempts");
    }
}
