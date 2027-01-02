package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.cun.ecommerce.config.OwnRules;
import com.cun.fixture.OpenApiContract;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Creates docs/openapi.json from the controllers and fails when the committed file is different, so every change of the API is
 * visible in the review. springdoc exists only in tests: the application has no address for the document.
 */
@SpringBootTest(
        properties = {
            "springdoc.api-docs.enabled=true",
            "springdoc.override-with-generic-response=false",
            "springdoc.paths-to-match=/api/**"
        })
@ActiveProfiles("nodb")
class OpenApiDocumentTests {

    private static final Path GENERATED = Path.of("target/openapi.json");
    /** Any endpoint with a body can answer these. */
    private static final Map<String, String> COMMON = Map.of(
            "400", "MALFORMED_REQUEST, or VALIDATION_FAILED with `errors`.",
            "403", "CSRF_TOKEN_INVALID: get a new token and repeat once.",
            "406", "NOT_ACCEPTABLE",
            "413", "CONTENT_TOO_LARGE: the body has more than 64 KiB.",
            "415", "UNSUPPORTED_MEDIA_TYPE",
            "500", "INTERNAL_ERROR");

    @Autowired
    WebApplicationContext application;

    /** Rules of every endpoint, which no controller repeats. */
    @TestConfiguration(proxyBeanMethods = false)
    static class CommonRules {

        @Bean
        OpenApiCustomizer commonRules() {
            return document -> {
                document.info(
                                new Info()
                                        .title("CUN API")
                                        .version("v1")
                                        .description(
                                                "Rules for all endpoints: docs/API_CONTRACT.md. Written by OpenApiDocumentTests."))
                        .servers(List.of(new Server().url("/")));
                if (document.getComponents() == null) {
                    document.components(new Components());
                }
                document.getComponents()
                        .addSecuritySchemes(
                                "session",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.APIKEY)
                                        .in(SecurityScheme.In.COOKIE)
                                        .name("__Host-CUN_SESSION")
                                        .description("CUN_SESSION on a local computer without HTTPS."));
                document.getComponents().addSchemas("Problem", problem()).addSchemas("FieldError", fieldError());
                document.getPaths()
                        .values()
                        .forEach(path -> path.readOperationsMap().forEach((method, operation) -> {
                            if (method != PathItem.HttpMethod.GET) {
                                operation.addParametersItem(csrfToken());
                            }
                            COMMON.forEach((status, text) -> {
                                var applies = operation.getRequestBody() != null
                                        || status.equals("500")
                                        || status.equals("406") && method == PathItem.HttpMethod.GET
                                        || status.equals("403") && method != PathItem.HttpMethod.GET;
                                // An endpoint with more reasons for the same status describes all of them itself.
                                if (applies && !operation.getResponses().containsKey(status)) {
                                    operation
                                            .getResponses()
                                            .addApiResponse(status, new ApiResponse().description(text));
                                }
                            });
                            operation.getResponses().forEach((status, response) -> {
                                response.addHeaderObject(
                                        "X-Request-ID",
                                        new Header()
                                                .description("The same as `requestId` in an error.")
                                                .schema(new StringSchema()));
                                if (status.startsWith("4") || status.startsWith("5")) {
                                    response.content(new Content()
                                            .addMediaType(
                                                    "application/problem+json",
                                                    new MediaType()
                                                            .schema(new Schema<>()
                                                                    .$ref("#/components/schemas/Problem"))));
                                }
                            });
                        }));
            };
        }

        private static Parameter csrfToken() {
            return new Parameter()
                    .in("header")
                    .name("X-XSRF-TOKEN")
                    .required(true)
                    .description(
                            "The value of the cookie XSRF-TOKEN, which every answer to a GET request sets if it is missing.")
                    .schema(new StringSchema());
        }

        private static Schema<?> problem() {
            return new ObjectSchema()
                    .description("RFC 9457. Decide by `code`, never by a text.")
                    .addProperty("type", new StringSchema())
                    .addProperty("title", new StringSchema())
                    .addProperty("status", new IntegerSchema())
                    .addProperty("detail", new StringSchema())
                    .addProperty("instance", new StringSchema().description("The path, without the query string."))
                    .addProperty("code", new StringSchema())
                    .addProperty("requestId", new StringSchema())
                    .addProperty(
                            "errors",
                            new ArraySchema()
                                    .items(new Schema<>().$ref("#/components/schemas/FieldError"))
                                    .description("Only for VALIDATION_FAILED. Never contains the rejected value."))
                    .required(List.of("type", "title", "status", "instance", "code", "requestId"));
        }

        private static Schema<?> fieldError() {
            return new ObjectSchema()
                    .addProperty("field", new StringSchema().description("Missing if the whole object is wrong."))
                    .addProperty("message", new StringSchema())
                    .required(List.of("message"));
        }
    }

    @Test
    void committedDocumentIsTheGeneratedOne() throws Exception {
        var generated = generate();
        Files.writeString(GENERATED, generated);

        assertThat(Files.readString(OpenApiContract.FILE).replace("\r\n", "\n"))
                .as(
                        "The API has changed. Review the difference, then copy backend/target/openapi.json to docs/openapi.json")
                .isEqualTo(generated);
    }

    @Test
    void documentDescribesRegistrationAndNoSecret() throws Exception {
        var document = JsonMapper.shared().readTree(generate());
        assertThat(document.path("openapi").asString()).startsWith("3.");
        // Nothing appears here by accident.
        assertThat(document.path("paths").propertyNames())
                .containsExactlyInAnyOrder(
                        "/api/v1/auth/register",
                        "/api/v1/auth/login",
                        "/api/v1/auth/logout",
                        "/api/v1/auth/me",
                        "/api/v1/auth/password-reset-requests",
                        "/api/v1/auth/password-resets",
                        "/api/v1/me",
                        "/api/v1/me/password",
                        "/api/v1/me/addresses",
                        "/api/v1/me/addresses/{id}",
                        "/api/v1/shop-applications",
                        "/api/v1/seller/shop");

        var register = document.at("/paths/~1api~1v1~1auth~1register/post");
        assertThat(register.path("responses").propertyNames())
                .containsExactlyInAnyOrder("201", "400", "403", "406", "409", "413", "415", "429", "500");
        assertThat(register.at("/parameters/0/name").asString()).isEqualTo("X-XSRF-TOKEN");
        assertThat(register.at("/parameters/0/required").asBoolean()).isTrue();
        assertThat(register.at("/responses/201/headers").propertyNames()).containsExactly("X-Request-ID");
        assertThat(register.at("/responses/429/headers").propertyNames()).contains("Retry-After");

        var schemas = document.at("/components/schemas");
        var request = schemas.path("RegisterRequest");
        assertThat(request.path("properties").propertyNames())
                .containsExactlyInAnyOrder("email", "password", "displayName");
        assertThat(request.path("required"))
                .extracting(JsonNode::asString)
                .contains("email", "password", "displayName");
        var password = request.at("/properties/password");
        assertThat(password.path("writeOnly").asBoolean()).isTrue();
        assertThat(password.path("minLength").asInt()).isEqualTo(15);
        assertThat(password.has("example") || password.has("default")).isFalse();
        assertThat(schemas.at("/User/properties").propertyNames())
                .containsExactlyInAnyOrder("id", "email", "displayName", "roles");
        assertThat(document.toString())
                .doesNotContainIgnoringCase(
                        "hash", "$2a$", "securityVersion", "security_version", "grant", "accountId");
        // The type for controllers, as a schema or as a parameter. The operation currentUser is another thing.
        assertThat(schemas.has("CurrentUser")).isFalse();
    }

    @Test
    void documentDescribesLoginLogoutAndCurrentUser() throws Exception {
        var paths = JsonMapper.shared().readTree(generate()).path("paths");
        var login = paths.at("/~1api~1v1~1auth~1login/post");
        assertThat(login.path("responses").propertyNames())
                .containsExactlyInAnyOrder("200", "400", "401", "403", "406", "413", "415", "429", "500");
        assertThat(login.at("/responses/403/description").asString()).contains("ACCOUNT_LOCKED", "CSRF_TOKEN_INVALID");
        assertThat(login.at("/responses/429/headers").propertyNames()).contains("Retry-After");
        assertThat(login.has("security")).isFalse();

        var logout = paths.at("/~1api~1v1~1auth~1logout/post");
        assertThat(logout.path("responses").propertyNames()).containsExactlyInAnyOrder("204", "401", "403", "500");
        assertThat(logout.at("/parameters/0/name").asString()).isEqualTo("X-XSRF-TOKEN");
        assertThat(logout.at("/security/0/session").isArray()).isTrue();

        var me = paths.at("/~1api~1v1~1auth~1me/get");
        assertThat(me.path("responses").propertyNames()).containsExactlyInAnyOrder("200", "401", "406", "500");
        assertThat(me.has("parameters")).isFalse();
        assertThat(me.at("/security/0/session").isArray()).isTrue();
    }

    @Test
    void documentDescribesPasswordReset() throws Exception {
        var document = JsonMapper.shared().readTree(generate());
        var request = document.at("/paths/~1api~1v1~1auth~1password-reset-requests/post");
        assertThat(request.path("responses").propertyNames())
                .containsExactlyInAnyOrder("202", "400", "403", "406", "413", "415", "429", "500");
        assertThat(request.at("/responses/202").has("content")).isFalse();
        assertThat(request.at("/responses/429/headers").propertyNames()).contains("Retry-After");

        var reset = document.at("/paths/~1api~1v1~1auth~1password-resets/post");
        assertThat(reset.path("responses").propertyNames())
                .containsExactlyInAnyOrder("204", "400", "403", "406", "413", "415", "429", "500");
        assertThat(reset.at("/responses/400/description").asString()).contains("RESET_LINK_INVALID");
        assertThat(reset.at("/parameters/0/name").asString()).isEqualTo("X-XSRF-TOKEN");
        assertThat(request.has("security") || reset.has("security")).isFalse();

        var body = document.at("/components/schemas/NewPasswordRequest");
        assertThat(body.path("properties").propertyNames()).containsExactlyInAnyOrder("token", "newPassword");
        assertThat(body.at("/properties/token/writeOnly").asBoolean()).isTrue();
        assertThat(body.at("/properties/newPassword/writeOnly").asBoolean()).isTrue();
    }

    @Test
    void documentDescribesTheAccountOfTheUser() throws Exception {
        var document = JsonMapper.shared().readTree(generate());
        var paths = document.path("paths");
        var statuses = Map.of(
                "/~1api~1v1~1me/patch", List.of("200", "400", "401", "403", "406", "413", "415", "500"),
                "/~1api~1v1~1me~1password/put", List.of("204", "400", "401", "403", "406", "413", "415", "429", "500"),
                "/~1api~1v1~1me~1addresses/get", List.of("200", "401", "406", "500"),
                "/~1api~1v1~1me~1addresses/post",
                        List.of("201", "400", "401", "403", "406", "409", "413", "415", "500"),
                "/~1api~1v1~1me~1addresses~1{id}/put",
                        List.of("200", "400", "401", "403", "404", "406", "413", "415", "500"),
                "/~1api~1v1~1me~1addresses~1{id}/delete", List.of("204", "400", "401", "403", "404", "500"));
        statuses.forEach((endpoint, expected) -> {
            var operation = paths.at(endpoint);
            assertThat(operation.path("responses").propertyNames())
                    .as(endpoint)
                    .containsExactlyInAnyOrderElementsOf(expected);
            assertThat(operation.at("/security/0/session").isArray())
                    .as(endpoint)
                    .isTrue();
        });
        assertThat(paths.at("/~1api~1v1~1me~1password/put/responses/400/description")
                        .asString())
                .contains("CURRENT_PASSWORD_WRONG");
        assertThat(paths.at("/~1api~1v1~1me~1addresses/post/responses/409/description")
                        .asString())
                .contains("ADDRESS_LIMIT_REACHED");

        // No request has a field for the owner or for a value that the server decides.
        var schemas = document.at("/components/schemas");
        assertThat(schemas.at("/ProfileRequest/properties").propertyNames()).containsExactly("displayName");
        assertThat(schemas.at("/PasswordChangeRequest/properties").propertyNames())
                .containsExactlyInAnyOrder("currentPassword", "newPassword");
        assertThat(schemas.at("/PasswordChangeRequest/properties/currentPassword/minLength")
                        .asInt())
                .isEqualTo(1);
        for (var password : schemas.at("/PasswordChangeRequest/properties")) {
            assertThat(password.path("writeOnly").asBoolean()).isTrue();
        }
        assertThat(schemas.at("/AddressRequest/properties").propertyNames())
                .containsExactlyInAnyOrder("recipient", "phone", "province", "ward", "street", "isDefault");
        assertThat(schemas.at("/AddressRequest/required"))
                .extracting(JsonNode::asString)
                .doesNotContain("isDefault")
                .hasSize(5);
        assertThat(schemas.at("/Address/properties").propertyNames())
                .containsExactlyInAnyOrder("id", "recipient", "phone", "province", "ward", "street", "isDefault");
    }

    @Test
    void documentDescribesTheOwnShop() throws Exception {
        var document = JsonMapper.shared().readTree(generate());
        var apply = document.at("/paths/~1api~1v1~1shop-applications/post");
        assertThat(apply.path("responses").propertyNames())
                .containsExactlyInAnyOrder("201", "400", "401", "403", "406", "409", "413", "415", "500");
        assertThat(apply.at("/responses/409/description").asString()).contains("SHOP_EXISTS");
        assertThat(apply.at("/responses/403/description").asString()).contains("ACCESS_DENIED", "CSRF_TOKEN_INVALID");
        assertThat(apply.at("/responses/201/headers").propertyNames()).contains("Location");
        var own = document.at("/paths/~1api~1v1~1seller~1shop/get");
        assertThat(own.path("responses").propertyNames()).containsExactlyInAnyOrder("200", "401", "404", "406", "500");
        // Nobody can ask for the shop of somebody else.
        assertThat(own.has("parameters")).isFalse();
        for (var operation : List.of(apply, own)) {
            assertThat(operation.at("/security/0/session").isArray()).isTrue();
        }

        var schemas = document.at("/components/schemas");
        assertThat(schemas.at("/ShopApplicationRequest/properties").propertyNames())
                .containsExactlyInAnyOrder("name", "description");
        assertThat(schemas.at("/ShopApplicationRequest/required"))
                .extracting(JsonNode::asString)
                .containsExactlyInAnyOrder("name", "description");
        assertThat(schemas.at("/OwnShop/properties").propertyNames())
                .containsExactlyInAnyOrder(
                        "name",
                        "slug",
                        "description",
                        "status",
                        "decisionReason",
                        "proposedName",
                        "nameReview",
                        "nameReviewReason",
                        "reviewRevision",
                        "version");
        assertThat(schemas.at("/OwnShop/required"))
                .extracting(JsonNode::asString)
                .containsExactlyInAnyOrder("name", "slug", "description", "status", "reviewRevision", "version");
    }

    private String generate() throws Exception {
        // Without the security filters: in the real chain this address is denied like any other, and EndpointCheck
        // would refuse it here too.
        var bytes = MockMvcBuilders.webAppContextSetup(application)
                .addFilters((request, response, chain) ->
                        chain.doFilter(OwnRules.accept((HttpServletRequest) request), response))
                .build()
                .perform(get("/v3/api-docs"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        var mapper = JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .build();
        // As maps, because only their keys can be sorted. A fixed order keeps the differences small.
        var sorted = mapper.readValue(new String(bytes, StandardCharsets.UTF_8), Map.class);
        return mapper.writeValueAsString(sorted).replace("\r\n", "\n") + "\n";
    }
}
