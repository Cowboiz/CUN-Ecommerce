package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.LoggableException;
import com.cun.ecommerce.identity.internal.persistence.PasswordResetTokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * A new password for somebody who has forgotten the old one. Not one transaction: the slow calculation must not hold a database
 * connection. {@link AccountChanges} checks everything again under a lock.
 */
@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final PasswordResetLimit resetLimit;
    private final ResetLinkWorker worker;
    private final PasswordResetTokens tokens;
    private final PasswordPolicy policy;
    private final PasswordHasher passwords;
    private final AccountChanges changes;
    private final LoginLimit loginLimit;
    private final PasswordChangeLimit changeLimit;

    PasswordResetService(
            PasswordResetLimit resetLimit,
            ResetLinkWorker worker,
            PasswordResetTokens tokens,
            PasswordPolicy policy,
            PasswordHasher passwords,
            AccountChanges changes,
            LoginLimit loginLimit,
            PasswordChangeLimit changeLimit) {
        this.resetLimit = resetLimit;
        this.worker = worker;
        this.tokens = tokens;
        this.policy = policy;
        this.passwords = passwords;
        this.changes = changes;
        this.loginLimit = loginLimit;
        this.changeLimit = changeLimit;
    }

    /** Does the same for every address and says nothing about it. Expects the normal form. */
    public void request(String email, String clientAddress) {
        resetLimit.countAddress(clientAddress);
        worker.submit(email);
    }

    /** Ends all sessions of the account, because its security version rises. Expects the password in its normal form. */
    public void reset(String tokenText, String newPassword, String clientAddress) {
        // Cheap questions first: bcrypt runs only for somebody who has a working link.
        var tokenHash = ResetToken.of(tokenText).map(ResetToken::hash).orElseThrow(ResetLinkInvalidException::new);
        var owner = tokens.ownerOfUsable(tokenHash).orElseThrow(ResetLinkInvalidException::new);
        policy.problemOf(newPassword, owner.email()).ifPresent(reason -> {
            throw new UnacceptablePasswordException(reason);
        });
        var passwordHash = passwords.hash(newPassword);
        if (!changes.resetPassword(owner.accountId(), tokenHash, passwordHash)) {
            throw new ResetLinkInvalidException();
        }
        log.atInfo()
                .addKeyValue("accountId", owner.accountId())
                .addKeyValue("clientAddress", clientAddress)
                .log("Password reset");
        try {
            loginLimit.forget(owner.email(), clientAddress);
            changeLimit.forget(owner.email());
        } catch (DataAccessException error) {
            // The password is changed, so the answer must not be an error. The counters end by themselves.
            log.warn("The wrong passwords before a password reset were not deleted", LoggableException.of(error));
        }
    }
}
