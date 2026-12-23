package com.expensebot.expenses.application;

import com.expensebot.accounts.Channel;
import com.expensebot.expenses.ExpenseCursor;
import com.expensebot.expenses.Granularity;
import com.expensebot.expenses.RegisteredExpense;
import com.expensebot.expenses.domain.Expense;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ExpenseRepository {
    void save(Expense expense);

    /** Empty when the expense does not exist or belongs to another user: the caller cannot tell them apart. */
    Optional<Expense> findByIdAndUserId(UUID id, UUID userId);

    /** Stores the editable fields (amount, description, category) of an expense that already exists. */
    void update(Expense expense);

    /**
     * A read model, not domain objects: the caller only shows them, and one query brings the category names too.
     *
     * @return the user's expenses stored through {@code channel} at {@code since} or later, newest first
     */
    List<RegisteredExpense> findRecent(UUID userId, Channel channel, Instant since);

    /**
     * The database adds up the amounts, so the expenses never reach the application.
     *
     * @return per category with spending, the user's total and number of expenses dated {@code from} to {@code to}
     * (both included); empty when there are none
     */
    List<CategorySpending> sumByCategory(UUID userId, LocalDate from, LocalDate to);

    /**
     * The database adds up the amounts per day or month, so the expenses never reach the application.
     *
     * @return per day or month with spending, oldest first, the user's total and number of expenses dated {@code from}
     * to {@code to} (both included); a month cut by the range only adds the days inside it. The expenses of
     * {@code excludedCategoryId} are left out; {@code null} keeps every category.
     */
    List<PeriodSpending> sumByPeriod(UUID userId, LocalDate from, LocalDate to, Granularity granularity,
                                     UUID excludedCategoryId);

    /**
     * @param after only the expenses that follow this position; {@code null} means from the newest one
     * @return up to {@code limit} expenses, newest first: by date, then by the time they were stored, then by id
     */
    List<ListedExpense> findPage(UUID userId, ExpenseCursor after, int limit);

    /** @return per day with expenses, the user's total dated {@code from} to {@code to} (both included) */
    Map<LocalDate, BigDecimal> sumByDay(UUID userId, LocalDate from, LocalDate to);
}
