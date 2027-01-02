package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.identity.internal.domain.Address;
import com.cun.ecommerce.identity.internal.persistence.AccountSecurity;
import com.cun.ecommerce.identity.internal.persistence.Addresses;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The delivery addresses of one account. Each change is one transaction that locks the account first, so changes of one account
 * run one after another. An exception undoes all of it, also a default that was already taken away.
 */
@Service
public class AddressService {

    static final int MAX_ADDRESSES = 20;

    private final AccountSecurity security;
    private final Addresses addresses;

    AddressService(AccountSecurity security, Addresses addresses) {
        this.security = security;
        this.addresses = addresses;
    }

    public List<Address> list(UUID accountId) {
        return addresses.of(accountId);
    }

    /** The first one is always the default. */
    @Transactional
    public Address add(CurrentUser login, Address.Content content) {
        lock(login);
        int existing = addresses.count(login.accountId());
        if (existing >= MAX_ADDRESSES) {
            throw new AddressLimitReachedException();
        }
        var stored = new Address.Content(
                content.recipient(),
                content.phone(),
                content.province(),
                content.ward(),
                content.street(),
                content.isDefault() || existing == 0);
        if (stored.isDefault()) {
            addresses.clearDefault(login.accountId());
        }
        return new Address(addresses.add(login.accountId(), stored), stored);
    }

    /** Replaces every value. If the default is replaced by one that is not, there is no default afterwards. */
    @Transactional
    public Address replace(CurrentUser login, UUID id, Address.Content content) {
        lock(login);
        if (content.isDefault()) {
            addresses.clearDefault(login.accountId());
        }
        return addresses.replace(login.accountId(), id, content).orElseThrow(AddressNotFoundException::new);
    }

    /** No other address becomes the default. The customer chooses, because a wrong parcel costs more than a click. */
    @Transactional
    public void delete(CurrentUser login, UUID id) {
        lock(login);
        if (!addresses.delete(login.accountId(), id)) {
            throw new AddressNotFoundException();
        }
    }

    private void lock(CurrentUser login) {
        if (!security.lockIfUnchanged(login.accountId(), login.securityVersion())) {
            throw new LoginEndedException();
        }
    }
}
