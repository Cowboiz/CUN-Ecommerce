package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.identity.internal.domain.Role;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Creates the account of a customer. Not one transaction: the attempt must stay counted when the rest fails, and the slow
 * calculation must not hold a database connection. Only storing the account and its role is one.
 */
@Service
public class RegistrationService {

    private final RegistrationLimit limit;
    private final PasswordHasher passwords;
    private final UserAccountRepository accounts;

    RegistrationService(RegistrationLimit limit, PasswordHasher passwords, UserAccountRepository accounts) {
        this.limit = limit;
        this.passwords = passwords;
        this.accounts = accounts;
    }

    public record Registered(UUID id, String email, String displayName, Set<Role> roles) {}

    /** Expects checked values in their normal form. There is no parameter for a role: everybody starts as a customer. */
    public Registered register(String email, String password, String displayName, String clientAddress) {
        limit.count(clientAddress);
        var account = new UserAccount(email, passwords.hash(password), displayName, Role.CUSTOMER);
        // No question before "does it exist": two requests could both get "no". The database decides once, here.
        var id = accounts.insertIfEmailIsFree(account).orElseThrow(EmailTakenException::new);
        return new Registered(id, email, displayName, account.getRoles());
    }
}
