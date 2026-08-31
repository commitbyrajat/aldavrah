package com.example.overdraft.bdd;

import io.cucumber.core.cli.Main;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CucumberCliTest {
    @Test
    void overdraftApplicationFeaturesPass() {
        String tags = System.getProperty("cucumber.filter.tags", "not @mcp");

        byte exitStatus = Main.run(new String[]{
                "classpath:features",
                "--glue", "com.example.overdraft.bdd",
                "--plugin", "pretty",
                "--tags", tags
        }, Thread.currentThread().getContextClassLoader());

        assertEquals(0, exitStatus);
    }
}
