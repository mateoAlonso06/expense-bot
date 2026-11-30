package com.expensebot.expenses.infrastructure.web;

import com.expensebot.accounts.ProvisionUserProfileUseCase;
import com.expensebot.config.SecurityConfig;
import com.expensebot.expenses.EditExpenseCommand;
import com.expensebot.expenses.EditExpenseUseCase;
import com.expensebot.expenses.ExpenseNotFoundException;
import com.expensebot.expenses.FutureMonthException;
import com.expensebot.expenses.GetMonthlySummaryUseCase;
import com.expensebot.expenses.MonthlySummary;
import com.expensebot.expenses.MonthlySummary.CategoryTotal;
import com.expensebot.expenses.RegisteredExpense;
import com.expensebot.expenses.UnknownCategoryException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ExpenseController.class)
@Import(SecurityConfig.class)
@Tag("web")
class ExpenseControllerTest {
    private static final UUID USER = UUID.randomUUID();
    private static final UUID EXPENSE = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private EditExpenseUseCase editExpense;
    @MockitoBean
    private GetMonthlySummaryUseCase getMonthlySummary;
    // Required by SecurityConfig, which wires the provisioning filter.
    @MockitoBean
    private ProvisionUserProfileUseCase provisionUserProfile;
    // Required by the resource server config; jwt() below bypasses real token decoding.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private ResultActions patchExpense(String body) throws Exception {
        return mockMvc.perform(patch("/api/expenses/{id}", EXPENSE)
                .with(jwt().jwt(token -> token.subject(USER.toString()).claim("email", "ana@example.com")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions getSummary(String query) throws Exception {
        return mockMvc.perform(get("/api/expenses/summary" + query)
                .with(jwt().jwt(token -> token.subject(USER.toString()).claim("email", "ana@example.com"))));
    }

    @Test
    void editsTheExpenseOfTheUserInTheToken() throws Exception {
        when(editExpense.execute(any())).thenReturn(new RegisteredExpense(EXPENSE, new BigDecimal("12500.00"),
                "ARS", "carnicería", "Alimentación", LocalDate.of(2026, 11, 13)));

        patchExpense("{\"amount\": 12500}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(EXPENSE.toString()))
                .andExpect(jsonPath("$.amount").value(12500.00))
                .andExpect(jsonPath("$.categoryName").value("Alimentación"))
                .andExpect(jsonPath("$.spentOn").value("2026-11-13"));
        verify(editExpense).execute(new EditExpenseCommand(USER, EXPENSE, new BigDecimal("12500"), null, null));
    }

    @Test
    void answersNotFoundForAnotherUsersOrAnUnknownExpense() throws Exception {
        when(editExpense.execute(any())).thenThrow(new ExpenseNotFoundException(EXPENSE));

        patchExpense("{\"amount\": 100}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Expense not found: " + EXPENSE));
    }

    @Test
    void rejectsAnUnknownCategory() throws Exception {
        var category = UUID.randomUUID();
        when(editExpense.execute(any())).thenThrow(new UnknownCategoryException(category));

        patchExpense("{\"categoryId\": \"" + category + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown category: " + category));
    }

    @Test
    void rejectsAnAmountThatIsNotPositiveBeforeReachingTheUseCase() throws Exception {
        patchExpense("{\"amount\": 0}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
        patchExpense("{\"amount\": -5}").andExpect(status().isBadRequest());
        verifyNoInteractions(editExpense);
    }

    @Test
    void rejectsAnAmountWithMoreThanTwoDecimals() throws Exception {
        patchExpense("{\"amount\": 10.123}").andExpect(status().isBadRequest());
        verifyNoInteractions(editExpense);
    }

    @Test
    void rejectsADescriptionLongerThanTheColumn() throws Exception {
        patchExpense("{\"description\": \"" + "x".repeat(256) + "\"}").andExpect(status().isBadRequest());
        verifyNoInteractions(editExpense);
    }

    @Test
    void rejectsAnAttemptToChangeAnImmutableField() throws Exception {
        patchExpense("{\"spentOn\": \"2020-01-01\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        patchExpense("{\"amount\": 100, \"sourceChannel\": \"WHATSAPP\"}").andExpect(status().isBadRequest());
        patchExpense("{\"originalMessage\": \"otro\"}").andExpect(status().isBadRequest());
        verifyNoInteractions(editExpense);
    }

    @Test
    void requiresAToken() throws Exception {
        mockMvc.perform(patch("/api/expenses/{id}", EXPENSE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(editExpense);
    }

    @Test
    void summarizesTheRequestedMonthOfTheUserInTheToken() throws Exception {
        var category = UUID.randomUUID();
        var month = YearMonth.of(2026, 10);
        when(getMonthlySummary.execute(USER, month)).thenReturn(new MonthlySummary(month, "ARS",
                new BigDecimal("15000.50"), 2, new BigDecimal("483.89"),
                List.of(new CategoryTotal(category, "Alimentación", new BigDecimal("15000.50"), 2,
                        new BigDecimal("100.0")))));

        getSummary("?month=2026-10")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-10"))
                .andExpect(jsonPath("$.currency").value("ARS"))
                .andExpect(jsonPath("$.total").value(15000.50))
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.dailyAverage").value(483.89))
                .andExpect(jsonPath("$.byCategory[0].categoryId").value(category.toString()))
                .andExpect(jsonPath("$.byCategory[0].name").value("Alimentación"))
                .andExpect(jsonPath("$.byCategory[0].total").value(15000.50))
                .andExpect(jsonPath("$.byCategory[0].count").value(2))
                .andExpect(jsonPath("$.byCategory[0].share").value(100.0));
    }

    @Test
    void leavesTheMonthToTheUseCaseWhenItIsNotSent() throws Exception {
        getSummary("").andExpect(status().isOk());
        verify(getMonthlySummary).execute(USER, null);
    }

    @Test
    void rejectsAMalformedMonth() throws Exception {
        for (String month : List.of("noviembre", "2026-13", "2026-11-05", "11-2026")) {
            getSummary("?month=" + month)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.detail").value("Failed to convert 'month' with value: '" + month + "'"));
        }
        verifyNoInteractions(getMonthlySummary);
    }

    @Test
    void rejectsAYearTheDatabaseCannotStore() throws Exception {
        getSummary("?month=-5000-01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Month must be like 2026-11"));
        verifyNoInteractions(getMonthlySummary);
    }

    @Test
    void rejectsAFutureMonth() throws Exception {
        var month = YearMonth.of(2026, 12);
        when(getMonthlySummary.execute(USER, month)).thenThrow(new FutureMonthException(month));

        getSummary("?month=2026-12")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Month 2026-12 has not started yet"));
    }

    @Test
    void summaryRequiresAToken() throws Exception {
        mockMvc.perform(get("/api/expenses/summary")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getMonthlySummary);
    }
}
