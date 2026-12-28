package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cun.ecommerce.CunApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** One rule must never decide about two controller methods, so the application does not even start with them. */
class UniqueEndpointsTests {

    /** The finding of the review: one PUBLIC rule for this path opened both, also the one that nobody had thought about. */
    @ParameterizedTest
    @ValueSource(classes = {Csv.class, Health.class})
    void applicationDoesNotStart(Class<?> second) {
        var application = new SpringApplicationBuilder(CunApplication.class, Json.class, second).profiles("nodb");

        assertThatThrownBy(() -> application.run("--server.port=0").close())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Two controller methods for one method and path, ")
                .hasMessageContaining(second.getName());
    }

    @ParameterizedTest
    @ValueSource(
            classes = {
                Csv.class,
                Header.class,
                Parameter.class,
                Answer.class,
                EveryMethod.class,
                OneOfTwoMethods.class,
                OneOfTwoPaths.class,
                OtherVariable.class
            })
    void noConditionMakesASecondEndpoint(Class<?> second) {
        assertThatThrownBy(() -> check(Json.class, second))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(Json.class.getName())
                .hasMessageContaining(second.getName());
    }

    @Test
    void differentMethodsAndPathsAreFine() {
        assertThatCode(() -> check(Json.class, Different.class)).doesNotThrowAnyException();
    }

    private static void check(Class<?>... controllers) {
        try (var context = new GenericWebApplicationContext()) {
            for (var controller : controllers) {
                context.registerBean(controller);
            }
            context.registerBean(RequestMappingHandlerMapping.class);
            context.refresh();
            assertThat(context.getBean(RequestMappingHandlerMapping.class).getHandlerMethods())
                    .hasSizeGreaterThan(controllers.length);
            new UniqueEndpoints(context).afterSingletonsInstantiated();
        }
    }

    @RestController
    static class Json {
        @PostMapping(path = "/twin", consumes = "application/json")
        void twin() {}

        @GetMapping("/twin/{id}")
        void one() {}
    }

    @RestController
    static class Csv {
        @PostMapping(path = "/twin", consumes = "text/csv")
        void second() {}
    }

    /** In another handler mapping than the one of Actuator. */
    @RestController
    static class Health {
        @GetMapping(path = "/api/actuator/health", params = "full")
        void second() {}
    }

    @RestController
    static class Header {
        @PostMapping(path = "/twin", headers = "X-Kind=other")
        void second() {}
    }

    @RestController
    static class Parameter {
        @PostMapping(path = "/twin", params = "kind=other")
        void second() {}
    }

    @RestController
    static class Answer {
        @PostMapping(path = "/twin", produces = "text/csv")
        void second() {}
    }

    @RestController
    static class EveryMethod {
        @RequestMapping(path = "/twin", consumes = "text/csv")
        void second() {}
    }

    @RestController
    static class OneOfTwoMethods {
        @RequestMapping(
                path = "/twin",
                method = {RequestMethod.PUT, RequestMethod.POST},
                consumes = "text/csv")
        void second() {}
    }

    @RestController
    static class OneOfTwoPaths {
        @PostMapping(
                path = {"/other", "/twin"},
                consumes = "text/csv")
        void second() {}
    }

    @RestController
    static class OtherVariable {
        @GetMapping(path = "/twin/{slug}", params = "kind=other")
        void second() {}
    }

    @RestController
    static class Different {
        @PutMapping("/twin")
        void otherMethod() {}

        @GetMapping("/twin")
        void anotherMethod() {}

        @PostMapping("/twin/{id}")
        void sameVariableOtherMethod() {}

        @GetMapping("/twin/mine")
        void moreSpecial() {}
    }
}
