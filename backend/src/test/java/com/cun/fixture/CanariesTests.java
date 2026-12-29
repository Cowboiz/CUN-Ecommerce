package com.cun.fixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The report of a failing privacy test is public in the logs of CI, so it must not contain what it has found. */
class CanariesTests {

    @Test
    void searchNamesTheKindAndNotTheValue() {
        var canaries = new Canaries();
        var value = canaries.add("password", "Pass" + UUID.randomUUID());
        canaries.add("phone", "0912345678");

        assertThat(canaries.in("a " + value.toUpperCase() + " b")).containsExactly("password");
        assertThat(canaries.in("\\x30393132333435363738")).containsExactly("phone");
        assertThat(canaries.in("nothing")).isEmpty();

        var tooShort = catchThrowable(() -> canaries.add("code", "1234"));
        assertThat(tooShort).hasMessageContaining("code");
        assertThat(tooShort.getMessage()).doesNotContain("1234");
    }

    /** The output of a program that failed is printed, because it explains the failure. */
    @Test
    void outputOfAFailedProgramIsShownWithoutValues(@TempDir Path directory) {
        var id = UUID.randomUUID().toString();
        var text = "mail" + id.replace("-", "") + "@example.test session=" + id
                + " link#token=AbC-_123 {bcrypt}$2a$04$abcdefghijk phone=0912345678 end";

        var error = catchThrowable(() -> SeparateProcess.outputOf(Program.class, directory, text));

        assertThat(error)
                .hasMessageContaining("mail***@example.test session=*** link#token=*** {bcrypt}*** phone=*** end");
    }

    static class Program {

        public static void main(String[] arguments) {
            System.out.println(arguments[0]);
            System.exit(3);
        }
    }
}
