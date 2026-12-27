package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;

/** Uses a real server, because error handling and cookies depend on the servlet container. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("nodb")
class SecurityBaselineTests {

    @LocalServerPort
    int port;

    @Autowired
    ApplicationContext context;

    RestTestClient client;

    @BeforeEach
    void connect() {
        client = RestTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build();
    }

    @Test
    void healthIsPublicAndShowsOnlyTheStatus() {
        client.get()
                .uri("/api/actuator/health")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .isEqualTo("{\"status\":\"UP\"}");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/",
                "/error",
                "/login",
                "/logout",
                "/actuator/health",
                "/api/v1/unknown",
                "/api/actuator",
                "/api/actuator/env",
                "/api/actuator/beans",
                "/api/actuator/heapdump",
                "/api/actuator/health/anything"
            })
    void everythingElseNeedsAuthentication(String path) {
        client.get()
                .uri(path)
                .header("X-Request-ID", "baseline-test")
                .exchange()
                .expectStatus()
                .isUnauthorized()
                // The CSRF cookie is expected. A session for a denied request is not.
                .expectCookie()
                .doesNotExist("JSESSIONID")
                .expectCookie()
                .doesNotExist("__Host-CUN_SESSION")
                .expectHeader()
                .doesNotExist(HttpHeaders.LOCATION)
                .expectHeader()
                .doesNotExist(HttpHeaders.WWW_AUTHENTICATE)
                .expectHeader()
                .valueEquals("X-Request-ID", "baseline-test")
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                // Strict: any other field, such as the reason for the denial, fails the test.
                .json(
                        problem(401, "Unauthorized", "Log in to continue.", path, "UNAUTHENTICATED"),
                        JsonCompareMode.STRICT);
    }

    private static String problem(int status, String title, String detail, String path, String code) {
        return """
                {"type": "about:blank", "title": "%s", "status": %d, "detail": "%s", "instance": "%s", "code": "%s",
                 "requestId": "baseline-test"}""".formatted(title, status, detail, path, code);
    }

    @Test
    void passwordInTheRequestIsIgnored() {
        client.get()
                .uri("/api/v1/unknown")
                .headers(headers -> headers.setBasicAuth("user", "password"))
                .exchange()
                .expectStatus()
                .isUnauthorized();
    }

    @Test
    void changeWithoutCsrfTokenIsForbidden() {
        client.post()
                .uri("/api/v1/unknown")
                .header("X-Request-ID", "baseline-test")
                .exchange()
                .expectStatus()
                .isForbidden()
                .expectCookie()
                .doesNotExist("JSESSIONID")
                .expectCookie()
                .doesNotExist("__Host-CUN_SESSION")
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .json(
                        problem(
                                403,
                                "Forbidden",
                                "The CSRF token is missing or no longer valid.",
                                "/api/v1/unknown",
                                "CSRF_TOKEN_INVALID"),
                        JsonCompareMode.STRICT);
    }

    @Test
    void changeWithCsrfTokenStillNeedsAuthentication() {
        client.post()
                .uri("/api/v1/unknown")
                .cookie("XSRF-TOKEN", "test-value")
                .header("X-XSRF-TOKEN", "test-value")
                .exchange()
                .expectStatus()
                .isUnauthorized();
    }

    @Test
    void otherOriginsGetNoCorsPermission() {
        client.get()
                .uri("/api/actuator/health")
                .header(HttpHeaders.ORIGIN, "https://other.example")
                .exchange()
                .expectHeader()
                .doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);
    }

    @Test
    void rejectedUrlIsReportedAsBadRequest() {
        client.get().uri("/api/v1/a;b=c").exchange().expectStatus().isBadRequest();
    }

    @Test
    void noUserExists() {
        assertThat(context.getBeanNamesForType(UserDetailsService.class)).isEmpty();
    }
}
