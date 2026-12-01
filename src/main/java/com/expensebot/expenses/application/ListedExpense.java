package com.expensebot.expenses.application;

import com.expensebot.expenses.ExpenseCursor;
import com.expensebot.expenses.ExpensePage;

import java.time.Instant;

/** An expense of the history, with the time it was stored: it is part of the position, but it is not shown. */
public record ListedExpense(ExpensePage.Item item, Instant createdAt) {

    ExpenseCursor position() {
        return new ExpenseCursor(item.spentOn(), createdAt, item.id());
    }
}
