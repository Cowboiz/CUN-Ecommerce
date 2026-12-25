package com.cun.fixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.cun.ecommerce.CunApplication;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/** Starts the application with exactly the given environment variables. Those of the developer have no influence. */
public final class ApplicationStart {

    private ApplicationStart() {}

    public static Throwable errorWith(Map<String, String> variables, Class<?>... extraConfiguration) {
        var environment = new StandardEnvironment() {
            @Override
            protected void customizePropertySources(MutablePropertySources sources) {
                sources.addLast(new SystemEnvironmentPropertySource(
                        SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, Map.copyOf(variables)));
            }
        };
        var error = catchThrowable(() -> new SpringApplicationBuilder(CunApplication.class)
                .sources(extraConfiguration)
                .environment(environment)
                .run("--server.port=0")
                .close());
        assertThat(error).as("the application must not start").isNotNull();
        return error;
    }
}
