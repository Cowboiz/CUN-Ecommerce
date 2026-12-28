package com.cun.ecommerce;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Entry point of the web application, and of the commands for an operator. The excluded auto-configuration would create a
 * user with a generated password and print it to the log.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class CunApplication {

    private static final String COMMAND = "--cun.command";
    private static final String FIRST_ADMIN = COMMAND + "=grant-first-admin";

    public static void main(String[] args) {
        var commands =
                Arrays.stream(args).filter(arg -> arg.startsWith(COMMAND)).toList();
        if (commands.isEmpty()) {
            SpringApplication.run(CunApplication.class, args);
        } else if (commands.equals(List.of(FIRST_ADMIN))) {
            System.exit(SpringApplication.exit(command().run(args)));
        } else {
            System.err.println("Unknown command. There is only " + FIRST_ADMIN);
            System.exit(2);
        }
    }

    /** No web server. Lazy, so that only what the command uses is created: many beans exist only for requests. */
    static SpringApplicationBuilder command() {
        return new SpringApplicationBuilder(CunApplication.class)
                .web(WebApplicationType.NONE)
                .lazyInitialization(true)
                .bannerMode(Banner.Mode.OFF)
                // The operator reads this window.
                .properties("logging.level.root=warn");
    }
}
