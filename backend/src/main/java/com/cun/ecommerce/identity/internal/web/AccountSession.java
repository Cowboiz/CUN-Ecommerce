package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.common.LoggableException;
import com.cun.ecommerce.common.RequestIdFilter;
import com.cun.ecommerce.identity.internal.application.AccountDetails;
import com.cun.ecommerce.identity.internal.application.IdentityProperties;
import com.cun.ecommerce.identity.internal.application.LoginService;
import com.cun.ecommerce.identity.internal.application.LoginService.Login;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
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

/**
 * Between the session and Spring Security. The session holds only four plain values, never an account, a role or an object
 * of Spring Security: those would be old copies, and a new release might not be able to read them. Who is logged in is asked
 * from the database in every request that needs to know, and only then.
 */
@Component
class AccountSession implements SecurityContextRepository {

    static final String ACCOUNT_ID = "accountId";
    static final String SECURITY_VERSION = "securityVersion";
    /** Milliseconds since 1970. */
    static final String LOGIN_TIME = "loginTime";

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
        var session = request.getSession();
        session.setAttribute(ACCOUNT_ID, login.account().id().toString());
        session.setAttribute(SECURITY_VERSION, login.securityVersion());
        session.setAttribute(LOGIN_TIME, Instant.now().toEpochMilli());
        csrfTokens.start(session, request);
        RequestIdFilter.logAccount(login.account().id());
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
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                account.get(), null, AuthorityUtils.createAuthorityList(roles)));
        return context;
    }

    private Optional<AccountDetails> accountOf(HttpSession session) {
        if (session.getAttribute(ACCOUNT_ID) instanceof String id
                && session.getAttribute(SECURITY_VERSION) instanceof Integer version
                && session.getAttribute(LOGIN_TIME) instanceof Long loginTime
                // From a release without it: no change could ever be allowed.
                && session.getAttribute(CsrfTokens.ATTRIBUTE) instanceof String
                // Requests extend the idle time, but never this.
                && Instant.now().isBefore(Instant.ofEpochMilli(loginTime).plus(maxAge))) {
            return logins.accountOfSession(UUID.fromString(id), version);
        }
        return Optional.empty();
    }

    /** Only {@link #start} creates a session. Saving a context here would store an object of Spring Security. */
    @Override
    public void saveContext(SecurityContext context, HttpServletRequest request, HttpServletResponse response) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean containsContext(HttpServletRequest request) {
        return request.getSession(false) != null;
    }
}
