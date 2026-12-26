package com.expensebot.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

import java.util.List;

/**
 * The defaults in application.yaml point at the local containers. In production a forgotten variable must stop
 * the application at startup instead of leaving it pointing at localhost or trusting the local identity provider.
 */
@Configuration
@Profile("prod")
public class ProductionSettingsCheck {

    private static final List<String> REQUIRED = List.of(
            "DB_HOST", "DB_NAME", "DB_USERNAME", "DB_PASSWORD",
            "AUTH_ISSUER_URI", "AUTH_AUDIENCE", "AUTH_JWS_ALGORITHM",
            "CORS_ALLOWED_ORIGINS");

    // A BeanFactoryPostProcessor runs before any regular bean is created, so this is the first failure reported.
    // The method is static so Spring can call it without creating this configuration class first.
    @Bean
    static BeanFactoryPostProcessor requireProductionSettings(Environment environment) {
        return beanFactory -> {
            List<String> missing = REQUIRED.stream()
                    .filter(name -> isMissing(environment, name))
                    .toList();
            if (!missing.isEmpty()) {
                // only the names: the values are secrets
                throw new IllegalStateException("Missing production settings: " + String.join(", ", missing));
            }
        };
    }

    private static boolean isMissing(Environment environment, String name) {
        String value = environment.getProperty(name);
        return value == null || value.isBlank();
    }
}
