package com.expensebot.expenses.infrastructure.web;

import com.expensebot.expenses.EditExpenseCommand;
import com.expensebot.expenses.EditExpenseUseCase;
import com.expensebot.expenses.GetMonthlySummaryUseCase;
import com.expensebot.expenses.MonthlySummary;
import com.expensebot.expenses.RegisteredExpense;
import jakarta.validation.Valid;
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

import java.time.YearMonth;
import java.util.UUID;

@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {
    private final EditExpenseUseCase editExpense;
    private final GetMonthlySummaryUseCase getMonthlySummary;

    public ExpenseController(EditExpenseUseCase editExpense, GetMonthlySummaryUseCase getMonthlySummary) {
        this.editExpense = editExpense;
        this.getMonthlySummary = getMonthlySummary;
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

    @PatchMapping("/{id}")
    public RegisteredExpense edit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                  @Valid @RequestBody EditExpenseRequest request) {
        return editExpense.execute(new EditExpenseCommand(userId(jwt), id,
                request.amount(), request.description(), request.categoryId()));
    }

    /**
     * The owner comes from the token, never from the request: a user can only reach their own expenses.
     * UserProvisioningFilter has already rejected any token whose subject is not a UUID.
     */
    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
