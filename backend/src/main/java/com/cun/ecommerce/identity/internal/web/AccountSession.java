package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.common.LoggableException;
import com.cun.ecommerce.common.RequestIdFilter;
import com.cun.ecommerce.identity.internal.application.AccountDetails;
import com.cun.ecommerce.identity.internal.application.IdentityProperties;
import com.cun.ecommerce.identity.internal.application.LoginService;
import com.cun.ecommerce.identity.internal.application.LoginService.Login;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.session.SessionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

/**
 * Between the session and Spring Security. The session holds only five plain values, never an account, a role or an object
 * of Spring Security: those would be old copies, and a new release might not be able to read them. Who is logged in is asked
 * from the database in every request that needs to know, and only then.
 */
@Component
class AccountSession implements SecurityContextRepository {

    static final String ACCOUNT_ID = "accountId";
    static final String SECURITY_VERSION = "securityVersion";
    /** Milliseconds since 1970. */
    static final String LOGIN_TIME = "loginTime";
    /** The grant of the role SELLER that the login saw, as text. */
    static final String SELLER_GRANT = "sellerGrant";
    /**
     * For everybody else. Always stored, because the application may add a missing value to a session in the database, but not
     * change one.
     */
    static final String NO_GRANT = "none";

    private static final Logger log = LoggerFactory.getLogger(AccountSession.class);

    private final LoginService logins;
    private final CsrfTokens csrfTokens;
    private final SessionRepository<?> stored;
    private final Duration maxAge;

    AccountSession(
            LoginService logins, CsrfTokens csrfTokens, SessionRepository<?> stored, IdentityProperties properties) {
        this.logins = logins;
        this.csrfTokens = csrfTokens;
        this.stored = stored;
        this.maxAge = properties.sessionMaxAge();
    }

    /**
     * Always a new session, also if the browser has one. Changing only its ID would not be enough: a request that is still
     * running with the old ID would write that ID back.
     */
    void start(Login login, HttpServletRequest request, HttpServletResponse response) {
        end(request, response);
        create(login.user(), Instant.now().toEpochMilli(), request);
        RequestIdFilter.logAccount(login.account().id());
    }

    /**
     * After a password change: a new session for the same login, which therefore still ends 12 hours after it. The password is
     * changed already, so a failure here is no error for the client: it loses its cookies and logs in again.
     *
     * <p>Takes the grant of the old session too, also if there was none. This is no new login, so a shop that was approved
     * meanwhile gives nothing here: nobody has proven who sits at this browser since.
     *
     * <p>Sends the answer. Otherwise the session would be stored after the controller, where nobody can catch a failure, and
     * the client would get an error for a change that has happened.
     *
     * @param securityVersion the one returned by this very change, never one read later: it could belong to a lock or a reset
     *     that has happened since, and the session would survive that
     */
    void renew(int securityVersion, HttpServletRequest request, HttpServletResponse response) throws IOException {
        var old = request.getSession(false);
        var before = userOf(old);
        var loginTime = (Long) old.getAttribute(LOGIN_TIME);
        csrfTokens.saveToken(null, request, response);
        try {
            old.invalidate();
            create(new CurrentUser(before.accountId(), securityVersion, before.sellerGrant()), loginTime, request);
            response.flushBuffer();
        } catch (DataAccessException | TransactionException error) {
            log.warn("No new session after a password change", LoggableException.of(error));
            abandon(request);
        }
    }

    /** Spring Session forgets the session before it asks the database, and then removes the cookie. */
    private static void abandon(HttpServletRequest request) {
        try {
            var session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
        } catch (DataAccessException | TransactionException error) {
            // The same failure again. A row that is left has an old version and is useless.
        }
    }

    /** The only place that stores who is logged in. An open session never gains a right, so it must be a new one. */
    private void create(CurrentUser user, long loginTime, HttpServletRequest request) {
        var session = request.getSession();
        if (!session.isNew()) {
            throw new IllegalStateException("The old session has not been ended");
        }
        session.setAttribute(ACCOUNT_ID, user.accountId().toString());
        session.setAttribute(SECURITY_VERSION, user.securityVersion());
        var grant = user.sellerGrant();
        session.setAttribute(SELLER_GRANT, grant == null ? NO_GRANT : grant.toString());
        session.setAttribute(LOGIN_TIME, loginTime);
        csrfTokens.start(session, request);
    }

    private static CurrentUser userOf(HttpSession session) {
        return new CurrentUser(
                UUID.fromString((String) session.getAttribute(ACCOUNT_ID)),
                (Integer) session.getAttribute(SECURITY_VERSION),
                grantOf(session));
    }

    /** Null is a customer: no grant, a session of M2, or something that nobody should have written. Never repaired here. */
    private static UUID grantOf(HttpSession session) {
        if (session.getAttribute(SELLER_GRANT) instanceof String grant && !grant.equals(NO_GRANT)) {
            try {
                return UUID.fromString(grant);
            } catch (IllegalArgumentException error) {
                return null;
            }
        }
        return null;
    }

    /** The CSRF token ends too. The next GET /auth/me gives a new one. */
    void end(HttpServletRequest request, HttpServletResponse response) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        csrfTokens.saveToken(null, request, response);
    }

    /** Spring Security calls this when a rule or a controller asks who is logged in. An exception ends the request. */
    @Override
    @SuppressWarnings("deprecation") // The other method of the interface calls this one, and only when it is needed.
    public SecurityContext loadContext(HttpRequestResponseHolder exchange) {
        var context = SecurityContextHolder.createEmptyContext();
        var session = exchange.getRequest().getSession(false);
        if (session == null) {
            return context;
        }
        var account = accountOf(session);
        if (account.isEmpty()) {
            // Useless from now on. Deleting it is only cleaning: the values above are what ends a session.
            // Not with invalidate(), which also deletes the cookie: if this answer arrives after another login, the
            // browser would lose its new session.
            try {
                stored.deleteById(session.getId());
            } catch (DataAccessException error) {
                // Still nobody is logged in.
                log.warn("An ended session was not deleted", LoggableException.of(error));
            }
            return context;
        }
        RequestIdFilter.logAccount(account.get().id());
        var roles = account.get().roles().stream()
                .map(role -> "ROLE_" + role.name())
                .toArray(String[]::new);
        var login = UsernamePasswordAuthenticationToken.authenticated(
                account.get(), null, AuthorityUtils.createAuthorityList(roles));
        // For CurrentUserParameter.
        login.setDetails(userOf(session));
        context.setAuthentication(login);
        return context;
    }

    private Optional<AccountDetails> accountOf(HttpSession session) {
        if (session.getAttribute(ACCOUNT_ID) instanceof String
                && session.getAttribute(SECURITY_VERSION) instanceof Integer
                && session.getAttribute(LOGIN_TIME) instanceof Long loginTime
                // From a release without it: no change could ever be allowed.
                && session.getAttribute(CsrfTokens.ATTRIBUTE) instanceof String
                // Requests extend the idle time, but never this.
                && Instant.now().isBefore(Instant.ofEpochMilli(loginTime).plus(maxAge))) {
            return logins.accountOfSession(userOf(session));
        }
        return Optional.empty();
    }

    /** Only {@link #start} and {@link #renew} create a session. Saving a context here would store an object of Spring Security. */
    @Override
    public void saveContext(SecurityContext context, HttpServletRequest request, HttpServletResponse response) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean containsContext(HttpServletRequest request) {
        return request.getSession(false) != null;
    }
}
