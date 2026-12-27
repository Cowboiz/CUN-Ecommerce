package com.cun.ecommerce.identity.internal.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.csrf.DeferredCsrfToken;
import org.springframework.stereotype.Component;

/**
 * With a session, only the token stored in it is valid. The cookie XSRF-TOKEN then only carries it to JavaScript and proves
 * nothing, because somebody who controls another host of the same domain could write it. A guest has no session, so there the
 * header is compared with the cookie.
 */
@Component
class CsrfTokens implements CsrfTokenRepository {

    static final String ATTRIBUTE = "csrfToken";

    /** JavaScript must read this cookie. */
    private final CookieCsrfTokenRepository cookies = CookieCsrfTokenRepository.withHttpOnlyFalse();

    /** One setting makes both cookies secure, so none can be forgotten. */
    CsrfTokens(@Value("${server.servlet.session.cookie.secure}") boolean secure) {
        cookies.setCookieCustomizer(
                cookie -> cookie.secure(secure).sameSite("Lax").path("/"));
    }

    /** What the header of this request must contain. An error of the database ends the request: nobody becomes a guest by it. */
    @Override
    public DeferredCsrfToken loadDeferredToken(HttpServletRequest request, HttpServletResponse response) {
        // Nothing to check and nothing to give, so no question to the database.
        boolean nothingToDo = HttpMethod.GET.matches(request.getMethod()) && cookies.loadToken(request) != null;
        var session = nothingToDo ? null : request.getSession(false);
        if (session == null) {
            return cookies.loadDeferredToken(request, response);
        }
        // Without a stored token nothing matches. Never the cookie instead.
        var stored = storedIn(session);
        return new Expected(stored != null ? stored : generateToken(request));
    }

    /** For a new session. */
    void start(HttpSession session, HttpServletRequest request) {
        session.setAttribute(ATTRIBUTE, generateToken(request).getToken());
    }

    /** Repairs also a cookie that a late answer of an ended session has overwritten. */
    void give(HttpServletRequest request, HttpServletResponse response) {
        var stored = storedIn(request.getSession(false));
        var cookie = cookies.loadToken(request);
        if (cookie == null || !cookie.getToken().equals(stored.getToken())) {
            cookies.saveToken(stored, request, response);
        }
    }

    private CsrfToken storedIn(HttpSession session) {
        return session.getAttribute(ATTRIBUTE) instanceof String value
                ? new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", value)
                : null;
    }

    @Override
    public CsrfToken generateToken(HttpServletRequest request) {
        return cookies.generateToken(request);
    }

    @Override
    public void saveToken(CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
        cookies.saveToken(token, request, response);
    }

    @Override
    public CsrfToken loadToken(HttpServletRequest request) {
        throw new UnsupportedOperationException("Without the response, a guest would get no token");
    }

    private record Expected(CsrfToken token) implements DeferredCsrfToken {

        @Override
        public CsrfToken get() {
            return token;
        }

        @Override
        public boolean isGenerated() {
            return false;
        }
    }
}
