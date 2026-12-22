package com.expensebot.config;

import com.expensebot.accounts.ProvisionUserProfileUseCase;
import com.expensebot.expenses.ListCategoriesUseCase;
import com.expensebot.expenses.infrastructure.web.CategoryController;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springdoc.webmvc.ui.SwaggerConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * With the default configuration (API_DOCS_ENABLED unset, as in production) neither the docs nor Swagger UI exist,
 * even though their paths are public.
 */
@WebMvcTest(CategoryController.class)
// Slice tests leave out springdoc's auto-configuration; it is brought in so the docs behave as in the app.
@ImportAutoConfiguration({SpringDocConfiguration.class, SpringDocConfigProperties.class,
        SpringDocWebMvcConfiguration.class, SwaggerConfig.class, SwaggerUiConfigProperties.class,
        SwaggerUiOAuthProperties.class})
@Import({SecurityConfig.class, OpenApiConfig.class})
@Tag("web")
class ApiDocsDisabledTest {

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private ListCategoriesUseCase listCategoriesUseCase;
    // Required by SecurityConfig, which wires the provisioning filter.
    @MockitoBean
    private ProvisionUserProfileUseCase provisionUserProfile;
    // Required by the resource server config.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/v3/api-docs/swagger-config", "/swagger-ui.html", "/swagger-ui/index.html"})
    void doesNotServeTheDocsByDefault(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isNotFound());
    }
}
