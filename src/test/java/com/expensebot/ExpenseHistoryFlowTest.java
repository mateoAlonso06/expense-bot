package com.expensebot;

import com.expensebot.accounts.Channel;
import com.expensebot.expenses.RegisterExpenseCommand;
import com.expensebot.expenses.RegisterExpenseUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The history as the web panel reads it: from the token in the request to the rows in PostgreSQL. Two users spend on
 * the same days, so a query that forgot the owner would show the expenses of the other one.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("flow")
class ExpenseHistoryFlowTest {
    private static final LocalDate DAY = LocalDate.of(2026, 10, 13);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private RegisterExpenseUseCase registerExpense;

    private UUID ana;
    private UUID bruno;

    @BeforeEach
    void twoUsersSpendOnTheSameDays() {
        ana = newUser();
        bruno = newUser();
        spent(ana, "ana 1", "100", DAY, "2026-10-13T15:00:00.123456Z");
        // Stored in the same millisecond as the previous one: only the microseconds tell them apart.
        spent(ana, "ana 2", "200", DAY, "2026-10-13T15:00:00.123200Z");
        spent(ana, "ana 3", "300", DAY.minusDays(1), "2026-10-12T15:00:00Z");
        spent(bruno, "bruno 1", "5000", DAY, "2026-10-13T16:00:00Z");
        spent(bruno, "bruno 2", "7000", DAY.minusDays(1), "2026-10-12T14:00:00Z");
    }

    @Test
    void eachUserListsOnlyTheirOwnExpensesAndDayTotals() throws Exception {
        JsonNode ofAna = getJson(ana, "/api/expenses");
        assertThat(descriptions(ofAna)).containsExactly("ana 1", "ana 2", "ana 3");
        assertThat(dayTotals(ofAna)).containsExactly("2026-10-13=300.00", "2026-10-12=300.00");

        JsonNode ofBruno = getJson(bruno, "/api/expenses");
        assertThat(descriptions(ofBruno)).containsExactly("bruno 1", "bruno 2");
        assertThat(dayTotals(ofBruno)).containsExactly("2026-10-13=5000.00", "2026-10-12=7000.00");
    }

    @Test
    void eachUserGetsOnlyTheirOwnMonthlySummary() throws Exception {
        JsonNode ofAna = getJson(ana, "/api/expenses/summary?month=2026-10");
        assertThat(ofAna.get("total").decimalValue()).isEqualByComparingTo("600");
        assertThat(ofAna.get("count").intValue()).isEqualTo(3);

        JsonNode ofBruno = getJson(bruno, "/api/expenses/summary?month=2026-10");
        assertThat(ofBruno.get("total").decimalValue()).isEqualByComparingTo("12000");
        assertThat(ofBruno.get("count").intValue()).isEqualTo(2);
    }

    @Test
    void followingTheCursorReturnsEveryExpenseOnce() throws Exception {
        List<String> seen = new ArrayList<>();
        String next = "/api/expenses?limit=1";
        while (next != null) {
            // Stops a cursor that does not move forward, instead of asking forever.
            assertThat(seen).hasSizeLessThan(3);
            JsonNode page = getJson(ana, next);
            seen.addAll(descriptions(page));
            JsonNode cursor = page.get("nextCursor");
            next = cursor.isNull() ? null : "/api/expenses?limit=1&before=" + cursor.asString();
        }
        assertThat(seen).containsExactly("ana 1", "ana 2", "ana 3");
    }

    @Test
    void theCursorOfAnotherUserGivesNoAccessToTheirExpenses() throws Exception {
        String cursorOfAna = getJson(ana, "/api/expenses?limit=1").get("nextCursor").asString();

        JsonNode page = getJson(bruno, "/api/expenses?before=" + cursorOfAna);

        // It is only a position: Bruno reads his own expenses that come after it.
        assertThat(descriptions(page)).containsExactly("bruno 2");
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO user_profile (id, email) VALUES (?, ?)", id, id + "@example.com");
        return id;
    }

    private void spent(UUID owner, String description, String amount, LocalDate spentOn, String createdAt) {
        UUID id = registerExpense.execute(List.of(new RegisterExpenseCommand(owner, new BigDecimal(amount),
                description, null, spentOn, Channel.TELEGRAM, description, UUID.randomUUID()))).getFirst().id();
        jdbc.update("UPDATE expense SET created_at = ? WHERE id = ?",
                Instant.parse(createdAt).atOffset(ZoneOffset.UTC), id);
    }

    private JsonNode getJson(UUID user, String url) throws Exception {
        String body = mockMvc.perform(get(url)
                        .with(jwt().jwt(token -> token.subject(user.toString()).claim("email", user + "@example.com"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new JsonMapper().readTree(body);
    }

    private static List<String> descriptions(JsonNode page) {
        List<String> descriptions = new ArrayList<>();
        for (JsonNode day : page.get("days")) {
            for (JsonNode expense : day.get("expenses")) {
                descriptions.add(expense.get("description").asString());
            }
        }
        return descriptions;
    }

    private static List<String> dayTotals(JsonNode page) {
        List<String> totals = new ArrayList<>();
        for (JsonNode day : page.get("days")) {
            totals.add(day.get("date").asString() + "=" + day.get("total").decimalValue().setScale(2));
        }
        return totals;
    }
}
