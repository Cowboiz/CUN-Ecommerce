package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.stereotype.Service;

/**
 * Who may log in, and whose session is still good. Not one transaction: the attempt must stay counted, and the slow
 * calculation must not hold a database connection. Rules V1 to V8: docs/M2_PLAN.md.
 */
@Service
public class LoginService {

    private static final Logger log = LoggerFactory.getLogger(LoginService.class);

    private final LoginLimit limit;
    private final PasswordHasher passwords;
    private final UserAccountRepository accounts;

    LoginService(LoginLimit limit, PasswordHasher passwords, UserAccountRepository accounts) {
        this.limit = limit;
        this.passwords = passwords;
        this.accounts = accounts;
    }

    /** @param user for the session: the version that belongs to the checked password, and the grant that this login saw */
    public record Login(AccountDetails account, CurrentUser user) {}

    /** Expects both values in their normal form. */
    public Login login(String email, String password, String clientAddress) {
        var attempt = limit.reserve(email, clientAddress);
        // Hash, status and version come from one query, so they belong together.
        var known = accounts.findByEmail(email);
        // Costs one calculation in every case, so the time does not show whether the account exists.
        var correct = passwords.matches(
                password, known.map(UserAccount::getPasswordHash).orElse(null));
        if (known.isEmpty()) {
            log(Level.INFO, "Login failed: unknown address", null, clientAddress);
            throw new InvalidCredentialsException();
        }
        var checked = known.get();
        if (!PasswordHasher.isReadable(checked.getPasswordHash())) {
            log(Level.ERROR, "Login failed: the stored password hash is damaged", checked.getId(), clientAddress);
            throw new InvalidCredentialsException();
        }
        if (!correct) {
            log(Level.INFO, "Login failed: wrong password", checked.getId(), clientAddress);
            throw new InvalidCredentialsException();
        }

        // The calculation takes long enough for a password change, a reset or a lock. One query, so status, version,
        // roles and grant are of one moment. A grant that is not committed by then is for the next login.
        var current = accounts.findById(checked.getId()).orElseThrow(InvalidCredentialsException::new);
        if (current.getSecurityVersion() != checked.getSecurityVersion()) {
            log(Level.WARN, "Login failed: the account has changed meanwhile", checked.getId(), clientAddress);
            throw new InvalidCredentialsException();
        }
        limit.passwordWasCorrect(attempt);
        if (current.getStatus() != AccountStatus.ACTIVE) {
            log(Level.WARN, "Login failed: the account is locked", checked.getId(), clientAddress);
            throw new AccountLockedException();
        }
        log(Level.INFO, "Login succeeded", checked.getId(), clientAddress);
        // The version from before the calculation. If the account changes from now on, this one is old and the session
        // useless.
        var grant = current.getSellerGrant();
        return new Login(
                AccountDetails.of(current, grant),
                new CurrentUser(checked.getId(), checked.getSecurityVersion(), grant));
    }

    /**
     * The account behind a session, with the roles that count for it now. Empty if the session no longer counts. A database error is an
     * exception and must end the request: it is neither a login nor a guest.
     */
    public Optional<AccountDetails> accountOfSession(CurrentUser user) {
        return accounts.findById(user.accountId())
                .filter(account -> account.getStatus() == AccountStatus.ACTIVE)
                .filter(account -> account.getSecurityVersion() == user.securityVersion())
                .map(account -> AccountDetails.of(account, user.sellerGrant()));
    }

    /** Never the email address: the log is for operators, and the ID is enough to find the account. */
    private static void log(Level level, String message, UUID accountId, String clientAddress) {
        var line = log.atLevel(level).addKeyValue("clientAddress", clientAddress);
        (accountId == null ? line : line.addKeyValue("accountId", accountId)).log(message);
    }
}
