package com.cun.ecommerce.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Only what SessionCsrfTests cannot show: later parts of Spring also ask for the session and would hide a mistake here. */
class CsrfTokensTests {

    private final CsrfTokens tokens = new CsrfTokens(true);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void databaseErrorIsNotAGuest() {
        assertThatThrownBy(() -> tokens.loadDeferredToken(withoutDatabase("POST"), response)
                        .get())
                .isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(response.getCookies()).isEmpty();
    }

    /** Public pages must not cost a question to the database, only because the browser has a session. */
    @Test
    void readingWithATokenCookieDoesNotAskForTheSession() {
        tokens.loadDeferredToken(withoutDatabase("GET"), response).get();

        assertThat(response.getCookies()).isEmpty();
    }

    private static MockHttpServletRequest withoutDatabase(String method) {
        var request = new MockHttpServletRequest(method, "/") {
            @Override
            public HttpSession getSession(boolean create) {
                throw new DataAccessResourceFailureException("No database");
            }
        };
        request.setCookies(new Cookie("XSRF-TOKEN", "made-up"));
        return request;
    }
}
