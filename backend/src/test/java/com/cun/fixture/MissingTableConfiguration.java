package com.cun.fixture;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;

/** Adds an entity without a table. It is outside the application's package, so no other test finds it. */
@TestConfiguration
@EntityScan(basePackageClasses = MissingTableConfiguration.class)
public class MissingTableConfiguration {

    @Entity(name = "missing_table")
    static class MissingTable {

        @Id
        Long id;
    }
}
