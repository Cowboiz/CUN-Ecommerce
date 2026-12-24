package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cun.ecommerce.CunApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

class DatabaseSettingsTests {

    @Test
    void missingPasswordStopsTheStartAndNamesTheVariable() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(CunApplication.class)
                        .run("--server.port=0")
                        .close())
                .hasStackTraceContaining("Could not resolve placeholder 'CUN_DB_");
    }
}
