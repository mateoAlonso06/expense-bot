package com.expensebot.expenses.infrastructure.web;

import com.expensebot.accounts.ProvisionUserProfileUseCase;
import com.expensebot.config.SecurityConfig;
import com.expensebot.expenses.CategoryTotal;
import com.expensebot.expenses.EditExpenseCommand;
import com.expensebot.expenses.EditExpenseUseCase;
import com.expensebot.expenses.ExpenseCursor;
import com.expensebot.expenses.ExpenseNotFoundException;
import com.expensebot.expenses.ExpensePage;
import com.expensebot.expenses.FutureMonthException;
import com.expensebot.expenses.GetMonthlySummaryUseCase;
import com.expensebot.expenses.GetSpendingByCategoryUseCase;
import com.expensebot.expenses.GetSpendingOverTimeUseCase;
import com.expensebot.expenses.Granularity;
import com.expensebot.expenses.InvalidPeriodException;
import com.expensebot.expenses.ListExpensesUseCase;
import com.expensebot.expenses.MonthlySummary;
import com.expensebot.expenses.PeriodTotal;
import com.expensebot.expenses.RegisteredExpense;
import com.expensebot.expenses.SpendingByCategory;
import com.expensebot.expenses.SpendingOverTime;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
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
    @MockitoBean
    private ListExpensesUseCase listExpenses;
    @MockitoBean
    private GetSpendingByCategoryUseCase getSpendingByCategory;
    @MockitoBean
    private GetSpendingOverTimeUseCase getSpendingOverTime;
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

    private ResultActions getSpendingByCategory(String query) throws Exception {
        return mockMvc.perform(get("/api/expenses/totals/by-category" + query)
                .with(jwt().jwt(token -> token.subject(USER.toString()).claim("email", "ana@example.com"))));
    }

    private ResultActions getSpendingOverTime(String query) throws Exception {
        return mockMvc.perform(get("/api/expenses/totals/over-time" + query)
                .with(jwt().jwt(token -> token.subject(USER.toString()).claim("email", "ana@example.com"))));
    }

    private ResultActions getExpenses(String query) throws Exception {
        return mockMvc.perform(get("/api/expenses" + query)
                .with(jwt().jwt(token -> token.subject(USER.toString()).claim("email", "ana@example.com"))));
    }

    @Test
    void editsTheExpenseOfTheUserInTheToken() throws Exception {
        when(editExpense.execute(any())).thenReturn(new RegisteredExpense(EXPENSE, new BigDecimal("12500.00"),
                "ARS", "carnicería", "Alimentación", LocalDate.of(2026, 11, 13), UUID.randomUUID()));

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

    @Test
    void addsUpTheRequestedPeriodByCategoryForTheUserInTheToken() throws Exception {
        var category = UUID.randomUUID();
        var from = LocalDate.of(2026, 12, 8);
        var to = LocalDate.of(2026, 12, 14);
        when(getSpendingByCategory.execute(USER, from, to)).thenReturn(new SpendingByCategory(from, to, "ARS",
                new BigDecimal("40000.00"), 8,
                List.of(new CategoryTotal(category, "Alimentación", new BigDecimal("40000.00"), 8,
                        new BigDecimal("100.0")))));

        getSpendingByCategory("?from=2026-12-08&to=2026-12-14")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-12-08"))
                .andExpect(jsonPath("$.to").value("2026-12-14"))
                .andExpect(jsonPath("$.currency").value("ARS"))
                .andExpect(jsonPath("$.total").value(40000.00))
                .andExpect(jsonPath("$.count").value(8))
                .andExpect(jsonPath("$.byCategory[0].categoryId").value(category.toString()))
                .andExpect(jsonPath("$.byCategory[0].name").value("Alimentación"))
                .andExpect(jsonPath("$.byCategory[0].total").value(40000.00))
                .andExpect(jsonPath("$.byCategory[0].count").value(8))
                .andExpect(jsonPath("$.byCategory[0].share").value(100.0));
    }

    @Test
    void leavesThePeriodToTheUseCaseWhenItIsNotSent() throws Exception {
        getSpendingByCategory("").andExpect(status().isOk());
        verify(getSpendingByCategory).execute(USER, null, null);
    }

    @Test
    void rejectsAMalformedDate() throws Exception {
        for (String date : List.of("2026-12", "2026-12-32", "17/12/2026", "hoy")) {
            getSpendingByCategory("?from=" + date)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.detail").value("Failed to convert 'from' with value: '" + date + "'"));
        }
        verifyNoInteractions(getSpendingByCategory);
    }

    @Test
    void rejectsAnInvalidPeriod() throws Exception {
        var from = LocalDate.of(2026, 12, 10);
        var to = LocalDate.of(2026, 12, 5);
        when(getSpendingByCategory.execute(USER, from, to))
                .thenThrow(new InvalidPeriodException("'from' must not be after 'to'"));

        getSpendingByCategory("?from=2026-12-10&to=2026-12-05")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("'from' must not be after 'to'"));
    }

    @Test
    void spendingByCategoryRequiresAToken() throws Exception {
        mockMvc.perform(get("/api/expenses/totals/by-category")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getSpendingByCategory);
    }

    @Test
    void addsUpTheRequestedPeriodOverTimeForTheUserInTheToken() throws Exception {
        var from = LocalDate.of(2026, 12, 1);
        var to = LocalDate.of(2026, 12, 2);
        when(getSpendingOverTime.execute(USER, from, to, Granularity.DAY, null)).thenReturn(new SpendingOverTime(from, to,
                "ARS", Granularity.DAY, new BigDecimal("12000.00"), 2,
                List.of(new PeriodTotal(from, new BigDecimal("0.00"), 0),
                        new PeriodTotal(to, new BigDecimal("12000.00"), 2))));

        getSpendingOverTime("?from=2026-12-01&to=2026-12-02&granularity=day")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-12-01"))
                .andExpect(jsonPath("$.to").value("2026-12-02"))
                .andExpect(jsonPath("$.currency").value("ARS"))
                .andExpect(jsonPath("$.granularity").value("day"))
                .andExpect(jsonPath("$.total").value(12000.00))
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.points.length()").value(2))
                .andExpect(jsonPath("$.points[0].start").value("2026-12-01"))
                .andExpect(jsonPath("$.points[0].total").value(0.00))
                .andExpect(jsonPath("$.points[0].count").value(0))
                .andExpect(jsonPath("$.points[1].start").value("2026-12-02"))
                .andExpect(jsonPath("$.points[1].total").value(12000.00))
                .andExpect(jsonPath("$.points[1].count").value(2));
    }

    private static SpendingOverTime noSpending(Granularity granularity) {
        var today = LocalDate.of(2026, 12, 17);
        return new SpendingOverTime(today, today, "ARS", granularity, new BigDecimal("0.00"), 0, List.of());
    }

    @Test
    void groupsByDayAndLeavesThePeriodToTheUseCaseWhenNothingIsSent() throws Exception {
        when(getSpendingOverTime.execute(USER, null, null, Granularity.DAY, null)).thenReturn(noSpending(Granularity.DAY));

        getSpendingOverTime("").andExpect(status().isOk());
        verify(getSpendingOverTime).execute(USER, null, null, Granularity.DAY, null);
    }

    @Test
    void groupsByMonthWhenAsked() throws Exception {
        when(getSpendingOverTime.execute(USER, null, null, Granularity.MONTH, null))
                .thenReturn(noSpending(Granularity.MONTH));

        getSpendingOverTime("?granularity=month")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granularity").value("month"));
        verify(getSpendingOverTime).execute(USER, null, null, Granularity.MONTH, null);
    }

    @Test
    void rejectsAnUnknownGranularity() throws Exception {
        for (String granularity : List.of("week", "year", "dia")) {
            getSpendingOverTime("?granularity=" + granularity)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail")
                            .value("Failed to convert 'granularity' with value: '" + granularity + "'"));
        }
        verifyNoInteractions(getSpendingOverTime);
    }

    @Test
    void rejectsAMalformedDateOverTime() throws Exception {
        getSpendingOverTime("?to=hoy")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Failed to convert 'to' with value: 'hoy'"));
        verifyNoInteractions(getSpendingOverTime);
    }

    @Test
    void rejectsAPeriodWithTooManyPoints() throws Exception {
        var from = LocalDate.of(2020, 1, 1);
        String message = "The period has more than 366 points; use a shorter period or a larger granularity";
        when(getSpendingOverTime.execute(USER, from, null, Granularity.DAY, null))
                .thenThrow(new InvalidPeriodException(message));

        getSpendingOverTime("?from=2020-01-01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(message));
    }

    @Test
    void passesTheExcludedCategoryToTheUseCase() throws Exception {
        var housing = UUID.randomUUID();
        when(getSpendingOverTime.execute(USER, null, null, Granularity.DAY, housing))
                .thenReturn(noSpending(Granularity.DAY));

        getSpendingOverTime("?excludeCategoryId=" + housing).andExpect(status().isOk());
    }

    @Test
    void rejectsAMalformedExcludedCategory() throws Exception {
        getSpendingOverTime("?excludeCategoryId=vivienda")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Failed to convert 'excludeCategoryId' with value: 'vivienda'"));
        verifyNoInteractions(getSpendingOverTime);
    }

    @Test
    void spendingOverTimeRequiresAToken() throws Exception {
        mockMvc.perform(get("/api/expenses/totals/over-time")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getSpendingOverTime);
    }

    @Test
    void listsTheNewestExpensesOfTheUserInTheToken() throws Exception {
        var category = UUID.randomUUID();
        var day = LocalDate.of(2026, 11, 13);
        var last = new ExpenseCursor(day, Instant.parse("2026-11-13T15:00:00.123456Z"), EXPENSE);
        when(listExpenses.execute(USER, 30, null)).thenReturn(new ExpensePage(
                List.of(new ExpensePage.Day(day, new BigDecimal("600.00"), List.of(new ExpensePage.Item(EXPENSE, null,
                        category, "Alimentación", new BigDecimal("300.00"), "gasté 300", day)))), last));

        getExpenses("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[0].date").value("2026-11-13"))
                .andExpect(jsonPath("$.days[0].total").value(600.00))
                .andExpect(jsonPath("$.days[0].expenses[0].id").value(EXPENSE.toString()))
                .andExpect(jsonPath("$.days[0].expenses[0].description").isEmpty())
                .andExpect(jsonPath("$.days[0].expenses[0].categoryId").value(category.toString()))
                .andExpect(jsonPath("$.days[0].expenses[0].categoryName").value("Alimentación"))
                .andExpect(jsonPath("$.days[0].expenses[0].amount").value(300.00))
                .andExpect(jsonPath("$.days[0].expenses[0].originalMessage").value("gasté 300"))
                .andExpect(jsonPath("$.days[0].expenses[0].spentOn").value("2026-11-13"))
                .andExpect(jsonPath("$.nextCursor").value(ExpenseCursorText.encode(last)));
    }

    @Test
    void continuesAfterTheCursorItReceived() throws Exception {
        var cursor = new ExpenseCursor(LocalDate.of(2026, 11, 13), Instant.parse("2026-11-13T15:00:00.123456Z"), EXPENSE);
        when(listExpenses.execute(USER, 5, cursor)).thenReturn(new ExpensePage(List.of(), null));

        getExpenses("?limit=5&before=" + ExpenseCursorText.encode(cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").isEmpty())
                .andExpect(jsonPath("$.nextCursor").isEmpty());
        verify(listExpenses).execute(USER, 5, cursor);
    }

    @Test
    void acceptsTheSmallestAndTheLargestLimit() throws Exception {
        when(listExpenses.execute(any(), anyInt(), any())).thenReturn(new ExpensePage(List.of(), null));

        getExpenses("?limit=1").andExpect(status().isOk());
        getExpenses("?limit=100").andExpect(status().isOk());
    }

    @Test
    void rejectsALimitOutOfRange() throws Exception {
        for (String limit : List.of("0", "-1", "101")) {
            getExpenses("?limit=" + limit)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Limit must be between 1 and 100"));
        }
        verifyNoInteractions(listExpenses);
    }

    @Test
    void rejectsALimitThatIsNotANumber() throws Exception {
        for (String limit : List.of("diez", "99999999999")) {
            getExpenses("?limit=" + limit)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Failed to convert 'limit' with value: '" + limit + "'"));
        }
        verifyNoInteractions(listExpenses);
    }

    @Test
    void rejectsAnInvalidCursor() throws Exception {
        for (String cursor : List.of("", "***", "bm90LWEtY3Vyc29y")) {
            mockMvc.perform(get("/api/expenses").param("before", cursor)
                            .with(jwt().jwt(token -> token.subject(USER.toString()).claim("email", "ana@example.com"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Invalid cursor"));
        }
        verifyNoInteractions(listExpenses);
    }

    @Test
    void listRequiresAToken() throws Exception {
        mockMvc.perform(get("/api/expenses")).andExpect(status().isUnauthorized());
        verifyNoInteractions(listExpenses);
    }
}
