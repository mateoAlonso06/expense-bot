package com.expensebot.expenses.infrastructure.web;

import com.expensebot.expenses.ExpensePage;

import java.util.List;

/** @param nextCursor sent back as {@code before} to get the next page; {@code null} on the last page */
record ExpensePageResponse(List<ExpensePage.Day> days, String nextCursor) {

    static ExpensePageResponse from(ExpensePage page) {
        String nextCursor = page.nextCursor() == null ? null : ExpenseCursorText.encode(page.nextCursor());
        return new ExpensePageResponse(page.days(), nextCursor);
    }
}
