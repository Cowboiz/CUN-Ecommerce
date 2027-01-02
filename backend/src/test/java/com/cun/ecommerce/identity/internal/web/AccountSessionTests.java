package com.cun.ecommerce.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.common.Role;
import com.cun.ecommerce.identity.internal.application.AccountDetails;
import com.cun.ecommerce.identity.internal.application.IdentityProperties;
import com.cun.ecommerce.identity.internal.application.LoginService;
import com.cun.ecommerce.identity.internal.application.LoginService.Login;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;

/** Which grant a session gets, and who writes it (SE-09). SellerGrantTests does the same with real sessions. */
class AccountSessionTests {

    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID GRANT = UUID.randomUUID();
    private static final AccountDetails DETAILS =
            new AccountDetails(ACCOUNT, "an@example.test", "An", Set.of(Role.CUSTOMER));

    private final LoginService logins = mock();
    private final SessionRepository<Session> stored = mock();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private AccountSession session;

    @BeforeEach
    void create() {
        IdentityProperties properties = mock();
        when(properties.sessionMaxAge()).thenReturn(Duration.ofHours(12));
        session = new AccountSession(logins, new CsrfTokens(true), stored, properties);
    }

    @AfterEach
    void forgetLogin() {
        SecurityContextHolder.clearContext();
    }

    private void start(UUID grant) {
        session.start(new Login(DETAILS, new CurrentUser(ACCOUNT, 3, grant)), request, response);
    }

    private Object storedGrant() {
        return request.getSession(false).getAttribute(AccountSession.SELLER_GRANT);
    }

    @Test
    void loginStoresItsGrantOrNone() {
        start(GRANT);
        assertThat(GRANT.toString().equals(storedGrant())).isTrue();

        // The same browser, as somebody else.
        start(null);
        assertThat(storedGrant()).isEqualTo("none");
        assertThat(Collections.list(request.getSession(false).getAttributeNames()))
                .containsExactlyInAnyOrder("accountId", "securityVersion", "loginTime", "sellerGrant", "csrfToken");
    }

    static Stream<Object> valuesWithoutRight() {
        return Stream.of("none", "", "NONE", "x", "true", GRANT + "x", true, 1L, GRANT);
    }

    @ParameterizedTest
    @MethodSource("valuesWithoutRight")
    void renewingNeverTurnsSomethingElseIntoAGrant(Object value) throws Exception {
        start(null);
        var old = request.getSession(false);
        old.setAttribute(AccountSession.SELLER_GRANT, value);

        session.renew(4, request, response);

        assertThat(request.getSession(false)).isNotSameAs(old);
        assertThat(storedGrant()).isEqualTo("none");
    }

    @Test
    void renewingCopiesWhatTheOldSessionHad() throws Exception {
        start(GRANT);
        var loginTime = request.getSession(false).getAttribute(AccountSession.LOGIN_TIME);
        session.renew(4, request, response);
        assertThat(GRANT.toString().equals(storedGrant())).isTrue();
        assertThat(request.getSession(false).getAttribute(AccountSession.LOGIN_TIME))
                .isEqualTo(loginTime);
        assertThat(request.getSession(false).getAttribute(AccountSession.SECURITY_VERSION))
                .isEqualTo(4);

        // A session of M2.
        request.getSession(false).removeAttribute(AccountSession.SELLER_GRANT);
        session.renew(5, request, new MockHttpServletResponse());
        assertThat(storedGrant()).isEqualTo("none");
    }

    /** As if ending the old session had been forgotten: nothing may be added to it. */
    @Test
    void openSessionIsRefused() {
        HttpSession open = mock();
        var careless = new MockHttpServletRequest() {
            @Override
            public HttpSession getSession(boolean create) {
                return create ? open : null;
            }

            @Override
            public HttpSession getSession() {
                return open;
            }
        };

        assertThatThrownBy(
                        () -> session.start(new Login(DETAILS, new CurrentUser(ACCOUNT, 3, GRANT)), careless, response))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The old session has not been ended");

        verify(open, never()).setAttribute(any(), any());
    }

    @ParameterizedTest
    @MethodSource("valuesWithoutRight")
    void unusableGrantIsNoGrantAndStaysAsItIs(Object value) {
        start(GRANT);
        request.getSession(false).setAttribute(AccountSession.SELLER_GRANT, value);
        when(logins.accountOfSession(any())).thenReturn(Optional.of(DETAILS));

        var context = load();

        verify(logins).accountOfSession(new CurrentUser(ACCOUNT, 3, null));
        assertThat(context.getAuthentication().getDetails()).isEqualTo(new CurrentUser(ACCOUNT, 3, null));
        assertThat(storedGrant()).isEqualTo(value);
    }

    @Test
    void missingGrantIsNotFilledIn() {
        start(GRANT);
        request.getSession(false).removeAttribute(AccountSession.SELLER_GRANT);
        when(logins.accountOfSession(any())).thenReturn(Optional.of(DETAILS));

        load();

        verify(logins).accountOfSession(new CurrentUser(ACCOUNT, 3, null));
        assertThat(storedGrant()).isNull();
    }

    @Test
    void controllerGetsTheCheckedUserOnly() {
        var parameter = new CurrentUserParameter();
        assertThatThrownBy(() -> parameter.resolveArgument(null, null, null, null))
                .isInstanceOf(IllegalStateException.class);

        start(GRANT);
        request.getSession(false)
                .setAttribute(AccountSession.LOGIN_TIME, Instant.now().toEpochMilli());
        when(logins.accountOfSession(any())).thenReturn(Optional.of(DETAILS));
        var context = load();
        SecurityContextHolder.setContext(context);

        assertThat(new CurrentUser(ACCOUNT, 3, GRANT).equals(parameter.resolveArgument(null, null, null, null)))
                .isTrue();
        // Spring Security writes this into its own log at the level DEBUG.
        assertThat(context.toString().contains(GRANT.toString())).isFalse();
    }

    @Test
    void onlyOneMethodStoresWhoIsLoggedIn() {
        var writers = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests()).importPackages("com.cun.ecommerce").stream()
                        .flatMap(type -> type.getMethodCallsFromSelf().stream())
                        .filter(call -> call.getTarget().getName().equals("setAttribute"))
                        .filter(call -> call.getTargetOwner().isAssignableTo(HttpSession.class)
                                || call.getTargetOwner().isAssignableTo(Session.class))
                        .map(call -> call.getOriginOwner().getSimpleName() + "."
                                + call.getOrigin().getName())
                        .distinct();

        assertThat(writers).containsExactlyInAnyOrder("AccountSession.create", "CsrfTokens.start");
    }

    @SuppressWarnings("deprecation")
    private SecurityContext load() {
        return session.loadContext(new HttpRequestResponseHolder(request, response));
    }
}
