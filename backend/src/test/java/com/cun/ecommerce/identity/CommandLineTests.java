package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.SeparateProcess;
import com.cun.fixture.TestDatabase;
import java.nio.file.Path;
import java.util.HashMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The command as the operator starts it, in its own process. Here it has no terminal (ID-10). */
@Tag("database")
class CommandLineTests {

    @TempDir
    Path directory;

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    @Test
    void withoutATerminalItRefusesAndEnds() throws Exception {
        var settings = new HashMap<>(TestDatabase.settings());
        settings.put("CUN_SMTP_HOST", "localhost");
        settings.put("CUN_MAIL_FROM", "CUN <no-reply@cun.test>");
        settings.put("CUN_SITE_URL", "https://shop.example.test");

        var output = SeparateProcess.outputOf(
                1, CunApplication.class, directory, settings, "--cun.command=grant-first-admin");

        assertThat(output)
                .contains("This command needs an interactive terminal. Nothing was changed.")
                .doesNotContain("Tomcat", "Email:");
    }
}
