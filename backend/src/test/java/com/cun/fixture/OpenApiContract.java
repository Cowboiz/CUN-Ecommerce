package com.cun.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient.Answer;
import java.nio.file.Path;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Compares real answers with docs/openapi.json, so that the document cannot promise something else. */
public final class OpenApiContract {

    public static final Path FILE = Path.of("../docs/openapi.json");

    private OpenApiContract() {}

    /** Status, headers, content type and the fields of the body must be the described ones. Returns the same answer. */
    public static Answer check(HttpMethod method, String path, Answer answer) {
        var document = JsonMapper.shared().readTree(FILE);
        var response = document.path("paths")
                .path(path.replaceAll("/[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}", "/{id}"))
                .path(method.name().toLowerCase())
                .path("responses")
                .path(String.valueOf(answer.status()));
        assertThat(response.isMissingNode())
                .as("%s %s answers %s, which is not described", method, path, answer.status())
                .isFalse();
        for (var header : response.path("headers").propertyNames()) {
            assertThat(answer.headers().getFirst(header)).as(header).isNotBlank();
        }
        if (answer.status() == 204 || !response.has("content")) {
            assertThat(answer.body()).isNull();
            assertThat(response.has("content")).isFalse();
            return answer;
        }
        var type = answer.headers().getContentType();
        assertThat(type).isNotNull();
        var schema = response.path("content")
                .path(type.getType() + "/" + type.getSubtype())
                .path("schema");
        assertThat(schema.isMissingNode()).as("%s is not described", type).isFalse();
        checkFields(document, schema, JsonMapper.shared().readTree(answer.body()), "body");
        return answer;
    }

    private static void checkFields(JsonNode document, JsonNode schema, JsonNode value, String place) {
        if (schema.has("$ref")) {
            var name = schema.path("$ref").asString().replaceFirst("^#/components/schemas/", "");
            checkFields(document, document.path("components").path("schemas").path(name), value, place);
            return;
        }
        var type = schema.path("type").asString();
        var matches = switch (type) {
            case "object" -> value.isObject();
            case "array" -> value.isArray();
            case "string" -> value.isString();
            case "integer" -> value.isIntegralNumber();
            case "boolean" -> value.isBoolean();
            default -> false;
        };
        assertThat(matches).as("%s has the type %s", place, type).isTrue();
        if (value.isObject()) {
            assertThat(schema.path("properties").propertyNames()).as(place).containsAll(value.propertyNames());
            schema.path("required")
                    .forEach(name -> assertThat(value.has(name.asString()))
                            .as("%s.%s", place, name.asString())
                            .isTrue());
            for (var field : value.propertyNames()) {
                checkFields(document, schema.path("properties").path(field), value.path(field), place + "." + field);
            }
        }
        value.values().forEach(item -> {
            if (value.isArray()) {
                checkFields(document, schema.path("items"), item, place + "[]");
            }
        });
        if (schema.has("enum")) {
            assertThat(schema.path("enum")).as(place).contains(value);
        }
    }
}
