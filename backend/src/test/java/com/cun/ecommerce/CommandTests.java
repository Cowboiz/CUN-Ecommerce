package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.SeparateProcess;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

/** The way from the command line to the command for the first admin. The command itself: FirstAdminCommandTests. */
class CommandTests {

    /** A typing mistake must not start the web application instead. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "--cun.command=grant-admin",
                "--cun.command",
                "--cun.command=",
                "--cun.commands=grant-first-admin"
            })
    void otherCommandsAreRefusedBeforeAnythingStarts(String argument, @TempDir Path directory) throws Exception {
        assertThat(SeparateProcess.outputOf(2, CunApplication.class, directory, Map.of(), argument))
                .isEqualToIgnoringNewLines("Unknown command. There is only --cun.command=grant-first-admin");
    }

    /** ID-10: also when somebody sets the property for the web application, for example with a variable. */
    @SpringBootTest(properties = "cun.command=grant-first-admin")
    @ActiveProfiles("nodb")
    @Nested
    class InTheWebApplication {

        @Test
        void theCommandDoesNotExist(@Autowired ApplicationContext application) {
            assertThat(application.getBeanDefinitionNames()).noneMatch(name -> name.contains("firstAdminCommand"));
            // The name is right: its neighbour is there.
            assertThat(application.getBeanDefinitionNames()).contains("accountChanges");
        }
    }
}
