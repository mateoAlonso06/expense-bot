package com.expensebot.channels.infrastructure.telegram.web;

import com.expensebot.channels.infrastructure.telegram.TelegramApi;
import com.expensebot.channels.infrastructure.telegram.TelegramApiException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@Tag("mocks")
class TelegramWebhookRegistrarTest {
    @Mock
    private TelegramApi telegramApi;

    // Cloud Run only gives full CPU while the container starts, so the call must not be left for afterwards.
    // This runner creates the beans and nothing else: no application startup hooks run after it.
    @Test
    void registersWhileTheContextStarts() {
        new ApplicationContextRunner()
                .withBean(TelegramApi.class, () -> telegramApi)
                .withUserConfiguration(TelegramWebhookRegistrar.class)
                .withPropertyValues("telegram.webhook.url=https://bot.example.com",
                        "telegram.webhook.secret-token=shared-secret")
                .run(context -> verify(telegramApi)
                        .setWebhook("https://bot.example.com/api/telegram/webhook", "shared-secret"));
    }

    @Test
    void registersTheWebhookAtTheEndpointPath() {
        new TelegramWebhookRegistrar(telegramApi, "https://bot.example.com", "shared-secret").afterSingletonsInstantiated();

        verify(telegramApi).setWebhook("https://bot.example.com/api/telegram/webhook", "shared-secret");
    }

    @Test
    void ignoresTrailingSlashesInThePublicUrl() {
        new TelegramWebhookRegistrar(telegramApi, "https://bot.example.com/", "shared-secret").afterSingletonsInstantiated();

        verify(telegramApi).setWebhook("https://bot.example.com/api/telegram/webhook", "shared-secret");
    }

    @Test
    void doesNothingWithoutAPublicUrl() {
        new TelegramWebhookRegistrar(telegramApi, "", "shared-secret").afterSingletonsInstantiated();

        verifyNoInteractions(telegramApi);
    }

    @Test
    void doesNothingWithoutASecret() {
        new TelegramWebhookRegistrar(telegramApi, "https://bot.example.com", "").afterSingletonsInstantiated();

        verifyNoInteractions(telegramApi);
    }

    @Test
    void doesNotFailTheStartupWhenTelegramRejectsTheWebhook() {
        doThrow(new TelegramApiException("setWebhook answered HTTP 400"))
                .when(telegramApi).setWebhook(anyString(), anyString());
        var registrar = new TelegramWebhookRegistrar(telegramApi, "https://bot.example.com", "shared-secret");

        assertThatCode(() -> registrar.afterSingletonsInstantiated()).doesNotThrowAnyException();
    }
}
