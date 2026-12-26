package com.expensebot;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A new Supabase project is not an empty database: enabling row level security on new tables creates a function in
 * the public schema. Production must still apply every migration from the first one.
 */
@SpringBootTest(properties = {
        "DB_HOST=unused", "DB_NAME=unused", "DB_USERNAME=unused", "DB_PASSWORD=unused",
        "AUTH_ISSUER_URI=https://issuer.example", "AUTH_AUDIENCE=authenticated", "AUTH_JWS_ALGORITHM=ES256",
        "CORS_ALLOWED_ORIGINS=https://app.example"})
@ActiveProfiles("prod")
@Tag("smoke")
class ProductionDatabaseTest {

    private static final PostgreSQLContainer POSTGRES = startNonEmptyDatabase();

    @Autowired
    private JdbcClient jdbcClient;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @Test
    void appliesEveryMigrationToASchemaThatAlreadyHasObjects() {
        long applied = jdbcClient.sql("select count(*) from flyway_schema_history where type = 'SQL' and success")
                .query(Long.class)
                .single();
        long categories = jdbcClient.sql("select count(*) from category")
                .query(Long.class)
                .single();

        assertThat(applied).isEqualTo(10);
        assertThat(categories).isEqualTo(7);
    }

    private static PostgreSQLContainer startNonEmptyDatabase() {
        PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
        postgres.start();
        try (Connection connection = postgres.createConnection("");
             Statement statement = connection.createStatement()) {
            statement.execute("create function public.existing_function() returns int language sql as 'select 1'");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return postgres;
    }
}
