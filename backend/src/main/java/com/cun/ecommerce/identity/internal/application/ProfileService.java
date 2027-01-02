package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** What the owner of an account may change about it. Not one transaction: see {@link #changePassword}. */
@Service
public class ProfileService {

    private static final Logger log = LoggerFactory.getLogger(ProfileService.class);

    private final UserAccountRepository accounts;
    private final PasswordPolicy policy;
    private final PasswordChangeLimit limit;
    private final PasswordHasher passwords;
    private final AccountChanges changes;

    ProfileService(
            UserAccountRepository accounts,
            PasswordPolicy policy,
            PasswordChangeLimit limit,
            PasswordHasher passwords,
            AccountChanges changes) {
        this.accounts = accounts;
        this.policy = policy;
        this.limit = limit;
        this.passwords = passwords;
        this.changes = changes;
    }

    /** Expects the normal form. No session ends. Returns the account with the new name. */
    public AccountDetails rename(AccountDetails account, String displayName) {
        accounts.rename(account.id(), displayName);
        return new AccountDetails(account.id(), account.email(), displayName, account.roles());
    }

    /**
     * Ends all sessions and reset links of the account. Expects both passwords in their normal form.
     *
     * <p>The two slow calculations hold no database connection, so {@link AccountChanges} checks the login again under a lock.
     *
     * @return the security version of exactly this change. Only a session with this number may continue.
     */
    public int changePassword(CurrentUser login, String currentPassword, String newPassword) {
        // Hash and version come from one query, so they belong together.
        var account = accounts.findById(login.accountId())
                .filter(it -> it.getSecurityVersion() == login.securityVersion())
                .orElseThrow(LoginEndedException::new);
        // Costs nothing, so it comes before the attempt is counted.
        policy.problemOf(newPassword, account.getEmail()).ifPresent(reason -> {
            throw new UnacceptablePasswordException(reason);
        });
        var attempt = limit.reserve(account.getEmail());
        if (!passwords.matches(currentPassword, account.getPasswordHash())) {
            logWrongPassword(account);
            throw new CurrentPasswordWrongException();
        }
        limit.passwordWasCorrect(attempt);
        int version = changes.changePassword(login, passwords.hash(newPassword));
        log.info("Password changed");
        return version;
    }

    /** The log has the account ID of the session already. */
    private static void logWrongPassword(UserAccount account) {
        if (PasswordHasher.isReadable(account.getPasswordHash())) {
            log.info("Password not changed: wrong current password");
        } else {
            log.error("Password not changed: the stored password hash is damaged");
        }
    }
}
