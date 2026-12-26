package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.cun.fixture.OpenApiContract;
import io.swagger.v3.oas.models.Components;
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
import io.swagger.v3.oas.models.servers.Server;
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
                document.getComponents().addSchemas("Problem", problem()).addSchemas("FieldError", fieldError());
                document.getPaths()
                        .values()
                        .forEach(path -> path.readOperationsMap().forEach((method, operation) -> {
                            if (operation.getRequestBody() != null) {
                                operation.addParametersItem(csrfToken());
                                COMMON.forEach((status, text) -> operation
                                        .getResponses()
                                        .addApiResponse(status, new ApiResponse().description(text)));
                            }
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
        assertThat(document.path("paths").propertyNames()).containsExactly("/api/v1/auth/register");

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
                .doesNotContainIgnoringCase("hash", "$2a$", "securityVersion", "security_version");
    }

    private String generate() throws Exception {
        // Without the security filters: in the real chain this address is denied like any other.
        var bytes = MockMvcBuilders.webAppContextSetup(application)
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
