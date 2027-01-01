package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.audit.AuditActor;
import com.cun.ecommerce.audit.AuditApi;
import com.cun.ecommerce.audit.AuditEvent;
import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.common.Role;
import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import com.cun.ecommerce.identity.internal.persistence.AccountSecurity;
import com.cun.ecommerce.identity.internal.persistence.PasswordResetTokens;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Each method is one transaction: everything happens or nothing. The account is locked first, so changes of one account run one
 * after another, and the conditions are checked again under the lock. Nothing slow may happen here: no bcrypt, no email.
 */
@Component
class AccountChanges {

    /** BR-18. */
    static final Duration LINK_VALIDITY = Duration.ofMinutes(30);

    private final AccountSecurity security;
    private final PasswordResetTokens tokens;
    private final AuditApi audit;

    AccountChanges(AccountSecurity security, PasswordResetTokens tokens, AuditApi audit) {
        this.security = security;
        this.tokens = tokens;
        this.audit = audit;
    }

    /** Ends all older links. False if the account is not active any more. */
    @Transactional
    public boolean createResetLink(UUID accountId, byte[] tokenHash) {
        if (!isActive(accountId)) {
            return false;
        }
        tokens.endAll(accountId);
        tokens.add(accountId, tokenHash, LINK_VALIDITY);
        return true;
    }

    /** False if the link does not work any more, or the account is locked. Then nothing has changed. */
    @Transactional
    public boolean resetPassword(UUID accountId, byte[] tokenHash, String passwordHash) {
        if (!isActive(accountId) || !tokens.use(accountId, tokenHash)) {
            return false;
        }
        security.setPassword(accountId, passwordHash);
        tokens.endAll(accountId);
        audit.append(new AuditActor.Account(accountId), new AuditEvent.PasswordReset(accountId));
        return true;
    }

    /**
     * Returns the security version of exactly this change.
     *
     * @throws LoginEndedException if the account is locked, or another change has ended the login. Nothing has changed then.
     */
    @Transactional
    public int changePassword(CurrentUser login, String passwordHash) {
        var accountId = login.accountId();
        if (!security.lockIfUnchanged(accountId, login.securityVersion())) {
            throw new LoginEndedException();
        }
        int version = security.setPassword(accountId, passwordHash);
        tokens.endAll(accountId);
        audit.append(new AuditActor.Account(accountId), new AuditEvent.PasswordChanged(accountId));
        return version;
    }

    enum Grant {
        GRANTED,
        ADMIN_EXISTS,
        ACCOUNT_CHANGED
    }

    /** @param checkedVersion security version that belongs to the password that was checked */
    @Transactional
    public Grant grantFirstAdmin(UUID accountId, int checkedVersion) {
        security.lockFirstAdmin();
        if (security.adminExists()) {
            return Grant.ADMIN_EXISTS;
        }
        if (!security.lockIfUnchanged(accountId, checkedVersion)) {
            return Grant.ACCOUNT_CHANGED;
        }
        security.addAdminRole(accountId);
        tokens.endAll(accountId);
        audit.append(new AuditActor.Command(), new AuditEvent.RoleGranted(accountId, Role.ADMIN));
        return Grant.GRANTED;
    }

    private boolean isActive(UUID accountId) {
        return security.lock(accountId)
                .filter(account -> account.status() == AccountStatus.ACTIVE)
                .isPresent();
    }
}
