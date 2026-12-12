package com.expensebot.conversation.infrastructure.llm;

import com.expensebot.conversation.application.CandidatePicker.Pick;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The model is a fake that answers a fixed text: these tests check the mapping and what is sent, not the model. */
@Tag("mocks")
class SpringAiCandidatePickerTest {
    private static final String OPTIONS = "1. yerba amanda · $9.000\n2. yerba playadito · $10.000";

    private final ChatModel chatModel = mock(ChatModel.class);
    private final SpringAiCandidatePicker picker;

    SpringAiCandidatePickerTest() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        picker = new SpringAiCandidatePicker(ChatClient.builder(chatModel));
    }

    private void modelAnswers(String text) {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(text)))));
    }

    @Test
    void readsTheChosenOption() {
        modelAnswers("{\"kind\": \"CHOSEN\", \"number\": 2}");

        assertThat(picker.pick("el segundo", OPTIONS)).isEqualTo(new Pick.Chosen(2));
    }

    @Test
    void readsAnUnclearReply() {
        modelAnswers("{\"kind\": \"UNCLEAR\", \"number\": null}");

        assertThat(picker.pick("la yerba", OPTIONS)).isEqualTo(new Pick.Unclear());
    }

    @Test
    void readsAReplyAboutSomethingElse() {
        modelAnswers("{\"kind\": \"OTHER\", \"number\": null}");

        assertThat(picker.pick("gasté 3000 en uber", OPTIONS)).isEqualTo(new Pick.Other());
    }

    @Test
    void aChoiceWithoutItsNumberIsUnclear() {
        modelAnswers("{\"kind\": \"CHOSEN\"}");

        assertThat(picker.pick("esa", OPTIONS)).isEqualTo(new Pick.Unclear());
    }

    @Test
    void anAnswerThatIsNotTheExpectedJsonIsUnclear() {
        modelAnswers("La segunda.");

        assertThat(picker.pick("el segundo", OPTIONS)).isEqualTo(new Pick.Unclear());
    }

    @Test
    void anAnswerWithoutAKindIsUnclear() {
        modelAnswers("{}");

        assertThat(picker.pick("el segundo", OPTIONS)).isEqualTo(new Pick.Unclear());
    }

    @Test
    void doesNotHideAProviderFailure() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("401 from the provider"));

        assertThatThrownBy(() -> picker.pick("el segundo", OPTIONS)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void sendsTheInstructionsAndOnlyTheOptionsAndTheReply() {
        modelAnswers("{\"kind\": \"CHOSEN\", \"number\": 1}");

        picker.pick("la {primera}", OPTIONS);

        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(prompt.capture());
        String sent = prompt.getValue().getInstructions().stream()
                .map(message -> message.getMessageType() + ": " + message.getText())
                .reduce("", (a, b) -> a + "\n" + b);
        assertThat(sent).contains("SYSTEM", "CHOSEN: the reply singles out exactly one option",
                "\"la última\" is the last option of the list");
        assertThat(sent).contains("USER", "Options:\n" + OPTIONS + "\nReply: la {primera}");
    }
}
