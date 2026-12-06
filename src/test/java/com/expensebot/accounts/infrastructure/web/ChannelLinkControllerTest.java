package com.expensebot.accounts.infrastructure.web;

import com.expensebot.accounts.Channel;
import com.expensebot.accounts.GetChannelLinkStatusUseCase;
import com.expensebot.accounts.ProvisionUserProfileUseCase;
import com.expensebot.config.SecurityConfig;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChannelLinkController.class)
@Import(SecurityConfig.class)
@Tag("web")
class ChannelLinkControllerTest {
    private static final String URL = "/api/channel-links";

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private GetChannelLinkStatusUseCase getChannelLinkStatus;
    // Required by SecurityConfig, which wires the provisioning filter.
    @MockitoBean
    private ProvisionUserProfileUseCase provisionUserProfile;
    // Required by the resource server config; jwt() below bypasses real token decoding.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void saysTelegramIsLinkedAndNothingElse() throws Exception {
        var userId = UUID.randomUUID();
        when(getChannelLinkStatus.execute(userId, Channel.TELEGRAM)).thenReturn(true);

        mockMvc.perform(get(URL).with(userToken(userId)))
                .andExpect(status().isOk())
                // strict: any extra field (an external id, a username...) fails the test
                .andExpect(content().json("""
                        {"telegram": {"linked": true}}""", JsonCompareMode.STRICT));
    }

    @Test
    void saysTelegramIsNotLinked() throws Exception {
        var userId = UUID.randomUUID();
        when(getChannelLinkStatus.execute(userId, Channel.TELEGRAM)).thenReturn(false);

        mockMvc.perform(get(URL).with(userToken(userId)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"telegram": {"linked": false}}""", JsonCompareMode.STRICT));
    }

    @Test
    void onlyAsksAboutTheUserInTheToken() throws Exception {
        var userId = UUID.randomUUID();

        mockMvc.perform(get(URL).with(userToken(userId)))
                .andExpect(status().isOk());

        verify(getChannelLinkStatus).execute(userId, Channel.TELEGRAM);
    }

    @Test
    void rejectsARequestWithoutAToken() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(getChannelLinkStatus);
    }

    private static RequestPostProcessor userToken(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()).claim("email", "ana@example.com"));
    }
}
