package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.client.RestTestClient;

/** A profile or a careless setting may expose more Actuator endpoints. The filter chain must still deny them. */
@ExtendWith(OutputCaptureExtension.class)
class SecurityMisconfigurationTests {

    @ParameterizedTest
    @ValueSource(strings = {"dev", "test", "local", "prod"})
    void restrictedEndpointsStayClosedInEveryProfile(String profile, CapturedOutput output) {
        try (var context = new SpringApplicationBuilder(CunApplication.class)
                .profiles(profile, "nodb")
                .run("--server.port=0", "--management.endpoints.web.exposure.include=*")) {
            var client = RestTestClient.bindToServer()
                    .baseUrl("http://localhost:" + context.getEnvironment().getProperty("local.server.port"))
                    .build();

            // Proves that the setting took effect, so the 401 below comes from the filter chain.
            assertThat(output).contains("Exposing").doesNotContain("Exposing 1 endpoint");
            for (var endpoint : new String[] {"env", "beans", "configprops", "loggers", "metrics", "mappings"}) {
                client.get()
                        .uri("/api/actuator/" + endpoint)
                        .exchange()
                        .expectStatus()
                        .isUnauthorized();
            }
            client.get().uri("/api/actuator/health").exchange().expectStatus().isOk();
            assertThat(output).doesNotContainIgnoringCase("password");
        }
    }
}
