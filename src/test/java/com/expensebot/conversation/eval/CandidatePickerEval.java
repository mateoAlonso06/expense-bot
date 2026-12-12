package com.expensebot.conversation.eval;

import com.expensebot.conversation.application.CandidatePicker;
import com.expensebot.conversation.application.CandidatePicker.Pick;
import com.expensebot.conversation.infrastructure.llm.SpringAiCandidatePicker;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.chat.memory.repository.jdbc.autoconfigure.JdbcChatMemoryRepositoryAutoConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real picker (one OpenAI call per case) over replies to "which expense?" and prints how each was read. Like
 * {@link ExtractionEval} it measures and never fails on a wrong pick: a human reads the table. Opt-in because it costs
 * tokens:
 * <pre>
 * RUN_LLM_TESTS=true ./mvnw test -Dtest=CandidatePickerEval
 * </pre>
 */
@SpringBootTest(classes = CandidatePickerEval.EvalConfig.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Tag("llm")
@EnabledIfEnvironmentVariable(named = "RUN_LLM_TESTS", matches = "true")
class CandidatePickerEval {

    // Listed oldest first, as the bot shows them.
    private static final String YERBAS = "1. yerba amanda · $9.000\n2. yerba playadito · $10.000";
    private static final String THREE = "1. nafta Shell · $4.000\n2. nafta YPF · $5.000\n3. nafta Axion · $6.500";

    private record Case(String options, String reply, Pick expected) {
    }

    private static final List<Case> CASES = List.of(
            new Case(YERBAS, "2", new Pick.Chosen(2)),
            new Case(YERBAS, "el segundo", new Pick.Chosen(2)),
            new Case(YERBAS, "la primera", new Pick.Chosen(1)),
            new Case(YERBAS, "la última", new Pick.Chosen(2)),
            new Case(YERBAS, "playadito", new Pick.Chosen(2)),
            new Case(YERBAS, "en yerba playadito", new Pick.Chosen(2)),
            new Case(YERBAS, "la amanda", new Pick.Chosen(1)),
            new Case(YERBAS, "la de 10 lucas", new Pick.Chosen(2)),
            new Case(YERBAS, "la de 9000", new Pick.Chosen(1)),
            new Case(YERBAS, "la amanda, pero eran 6000", new Pick.Chosen(1)),
            new Case(THREE, "la del medio", new Pick.Chosen(2)),
            new Case(THREE, "axion", new Pick.Chosen(3)),
            new Case(YERBAS, "la yerba", new Pick.Unclear()),
            new Case(YERBAS, "esa", new Pick.Unclear()),
            new Case(THREE, "la nafta", new Pick.Unclear()),
            new Case(YERBAS, "gasté 3000 en uber", new Pick.Other()),
            new Case(YERBAS, "dejá", new Pick.Other()),
            new Case(YERBAS, "ninguna", new Pick.Other()),
            new Case(YERBAS, "hola", new Pick.Other()),
            new Case(YERBAS, "categoría ocio", new Pick.Other()));

    // No database: Spring AI's JDBC chat memory does not back off without a DataSource, so it is excluded.
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class, JdbcChatMemoryRepositoryAutoConfiguration.class})
    @Import(SpringAiCandidatePicker.class)
    static class EvalConfig {
    }

    @Autowired
    private CandidatePicker picker;
    @Autowired
    private ChatModel chatModel;

    @Test
    void readsEveryReplyAndPrintsTheTable() {
        List<String> rows = new ArrayList<>();
        int hits = 0;
        for (Case c : CASES) {
            Pick actual = picker.pick(c.reply(), c.options());
            boolean hit = actual.equals(c.expected());
            hits += hit ? 1 : 0;
            rows.add("%s | %-28s | expected %-10s | got %s".formatted(hit ? "ok  " : "FAIL", c.reply(),
                    c.expected(), actual));
        }

        System.out.printf("%nCandidate picker, model %s: %d/%d%n%s%n", chatModel.getDefaultOptions().getModel(),
                hits, CASES.size(), String.join("\n", rows));
        assertThat(rows).hasSize(CASES.size());
    }
}
