package com.contentplanner;

import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Real PostgreSQL for integration tests: Testcontainers when Docker is available (CI), otherwise
 * the database named by TEST_DB_URL. Scheduled jobs are off so tests trigger them themselves.
 */
@SpringBootTest(properties = {
        "app.demo.enabled=false",
        "app.jobs.enabled=false",
        "app.storage.local-dir=build/test-media"
})
@EnabledIf("com.contentplanner.PostgresTestBase#databaseAvailable")
public abstract class PostgresTestBase {

    private static PostgreSQLContainer<?> postgres;

    public static boolean databaseAvailable() {
        if (System.getenv("TEST_DB_URL") != null) {
            return true;
        }
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable ex) {
            return false;
        }
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        String url = System.getenv("TEST_DB_URL");
        if (url != null) {
            registry.add("spring.datasource.url", () -> url);
            registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("TEST_DB_USERNAME", "travel"));
            registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", "travel"));
            return;
        }
        if (postgres == null) {
            postgres = new PostgreSQLContainer<>("postgres:16-alpine");
            postgres.start();
        }
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
}
