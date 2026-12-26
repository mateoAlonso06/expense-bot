package com.expensebot.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionSettingsCheckTest {

    private static final String[] ALL_SETTINGS = {
            "DB_HOST=db", "DB_NAME=postgres", "DB_USERNAME=user", "DB_PASSWORD=secret",
            "AUTH_ISSUER_URI=https://issuer.example", "AUTH_AUDIENCE=authenticated", "AUTH_JWS_ALGORITHM=ES256",
            "CORS_ALLOWED_ORIGINS=https://app.example"};

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(ProductionSettingsCheck.class);

    @Test
    void startsInProductionWithEverySettingPresent() {
        runner.withPropertyValues("spring.profiles.active=prod")
                .withPropertyValues(ALL_SETTINGS)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void refusesToStartInProductionNamingEveryMissingOrBlankSetting() {
        runner.withPropertyValues("spring.profiles.active=prod")
                .withPropertyValues(ALL_SETTINGS)
                .withPropertyValues("DB_PASSWORD=", "AUTH_ISSUER_URI= ")
                .run(context -> assertThat(context).getFailure()
                        .hasMessage("Missing production settings: DB_PASSWORD, AUTH_ISSUER_URI"));
    }

    // the database and Flyway beans fail with their own, less useful error when a setting is missing
    @Test
    void checksTheSettingsBeforeAnyOtherBeanIsCreated() {
        new ApplicationContextRunner()
                .withBean("database", Object.class, () -> {
                    throw new IllegalStateException("could not connect");
                })
                .withUserConfiguration(ProductionSettingsCheck.class)
                .withPropertyValues("spring.profiles.active=prod")
                .run(context -> assertThat(context).getFailure()
                        .hasMessageStartingWith("Missing production settings: DB_HOST"));
    }

    @Test
    void doesNotRequireAnythingOutsideProduction() {
        runner.run(context -> assertThat(context).hasNotFailed());
    }
}
