package com.expensebot.expenses.infrastructure.web;

import com.expensebot.expenses.EditExpenseCommand;
import com.expensebot.expenses.EditExpenseUseCase;
import com.expensebot.expenses.ExpenseCursor;
import com.expensebot.expenses.GetMonthlySummaryUseCase;
import com.expensebot.expenses.GetSpendingByCategoryUseCase;
import com.expensebot.expenses.GetSpendingOverTimeUseCase;
import com.expensebot.expenses.Granularity;
import com.expensebot.expenses.ListExpensesUseCase;
import com.expensebot.expenses.MonthlySummary;
import com.expensebot.expenses.RegisteredExpense;
import com.expensebot.expenses.SpendingByCategory;
import com.expensebot.expenses.SpendingOverTime;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {
    private static final int MAX_LIMIT = 100;

    private final EditExpenseUseCase editExpense;
    private final GetMonthlySummaryUseCase getMonthlySummary;
    private final ListExpensesUseCase listExpenses;
    private final GetSpendingByCategoryUseCase getSpendingByCategory;
    private final GetSpendingOverTimeUseCase getSpendingOverTime;

    public ExpenseController(EditExpenseUseCase editExpense, GetMonthlySummaryUseCase getMonthlySummary,
                             ListExpensesUseCase listExpenses, GetSpendingByCategoryUseCase getSpendingByCategory,
                             GetSpendingOverTimeUseCase getSpendingOverTime) {
        this.editExpense = editExpense;
        this.getMonthlySummary = getMonthlySummary;
        this.listExpenses = listExpenses;
        this.getSpendingByCategory = getSpendingByCategory;
        this.getSpendingOverTime = getSpendingOverTime;
    }

    /** @param before the {@code nextCursor} of the previous page; without it, the newest expenses */
    @GetMapping
    public ExpensePageResponse list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "30") int limit,
                                    @RequestParam(required = false) String before) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Limit must be between 1 and " + MAX_LIMIT);
        }
        ExpenseCursor after = before == null ? null : cursor(before);
        return ExpensePageResponse.from(listExpenses.execute(userId(jwt), limit, after));
    }

    /** @param month as {@code 2026-11}; without it, the current month */
    @GetMapping("/summary")
    public MonthlySummary summary(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) YearMonth month) {
        // YearMonth also parses years before 1 ("-5000-01"), which can fall outside the dates PostgreSQL accepts.
        if (month != null && month.getYear() < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Month must be like 2026-11");
        }
        return getMonthlySummary.execute(userId(jwt), month);
    }

    /**
     * @param from first day, as {@code 2026-12-01}, included
     * @param to   last day, included; the defaults are in {@link GetSpendingByCategoryUseCase}
     */
    @GetMapping("/totals/by-category")
    public SpendingByCategory spendingByCategory(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return getSpendingByCategory.execute(userId(jwt), from, to);
    }

    /**
     * @param from              first day, as {@code 2026-12-01}, included
     * @param to                last day, included; the defaults are in {@link GetSpendingByCategoryUseCase}
     * @param granularity       {@code day} or {@code month}: the size of each point
     * @param excludeCategoryId a category left out of the totals, such as housing; without it, every category counts
     */
    @GetMapping("/totals/over-time")
    public SpendingOverTimeResponse spendingOverTime(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "day") Granularity granularity,
            @RequestParam(required = false) UUID excludeCategoryId) {
        SpendingOverTime spending = getSpendingOverTime.execute(userId(jwt), from, to, granularity,
                excludeCategoryId);
        return SpendingOverTimeResponse.from(spending);
    }

    @PatchMapping("/{id}")
    public RegisteredExpense edit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                  @Valid @RequestBody EditExpenseRequest request) {
        return editExpense.execute(new EditExpenseCommand(userId(jwt), id,
                request.amount(), request.description(), request.categoryId()));
    }

    private static ExpenseCursor cursor(String text) {
        try {
            return ExpenseCursorText.decode(text);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cursor", e);
        }
    }

    /**
     * The owner comes from the token, never from the request: a user can only reach their own expenses.
     * UserProvisioningFilter has already rejected any token whose subject is not a UUID.
     */
    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
