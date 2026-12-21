package com.expensebot.conversation.eval;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.model.ChatResponse;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the text the model answered, before the extractor turns it into an {@code Extraction}. It shows whether a
 * wrong result comes from the model's answer or from how the code reads it. The eval runs one case at a time, so a
 * plain list is enough: {@link #clear()} before a case, {@link #answers()} after it.
 */
class RawAnswerRecorder implements CallAdvisor {

    private final List<String> answers = new ArrayList<>();

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        ChatClientResponse response = chain.nextCall(request);
        ChatResponse chatResponse = response.chatResponse();
        if (chatResponse != null && chatResponse.getResult() != null) {
            String text = chatResponse.getResult().getOutput().getText();
            answers.add(text);
        }
        return response;
    }

    void clear() {
        answers.clear();
    }

    /** Every answer since {@link #clear()}, in call order: the intent first, then the reading. */
    List<String> answers() {
        return List.copyOf(answers);
    }

    @Override
    public String getName() {
        return "RawAnswerRecorder";
    }

    @Override
    public int getOrder() {
        return 0;
    }
}
