package com.expensebot;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The application as it runs on the public internet: only the health endpoint of Actuator is served. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "DB_HOST=unused", "DB_NAME=unused", "DB_USERNAME=unused", "DB_PASSWORD=unused",
        "AUTH_ISSUER_URI=https://issuer.example", "AUTH_AUDIENCE=authenticated", "AUTH_JWS_ALGORITHM=ES256",
        "CORS_ALLOWED_ORIGINS=https://app.example"})
@ActiveProfiles("prod")
@AutoConfigureMockMvc
@AutoConfigureMetrics
@Tag("smoke")
class ProductionProfileTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void servesHealthWithoutAToken() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void doesNotServeMetricsOrInfo() throws Exception {
        for (String path : new String[]{"/actuator/prometheus", "/actuator/info"}) {
            int status = mockMvc.perform(get(path)).andReturn().getResponse().getStatus();

            assertThat(status).as(path).isIn(401, 404);
        }
    }
}
