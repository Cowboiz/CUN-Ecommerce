package com.cun.ecommerce;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Entry point. The excluded auto-configuration would create a user with a generated password and print it to the log. CUN
 * has no login until M2, so no user may exist.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class CunApplication {

    public static void main(String[] args) {
        SpringApplication.run(CunApplication.class, args);
    }
}
