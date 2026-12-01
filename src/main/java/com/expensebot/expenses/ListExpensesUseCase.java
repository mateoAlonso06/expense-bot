package com.expensebot.expenses;

import java.util.UUID;

/** A user's expenses going back in time, one page at a time (web panel: Movimientos). */
public interface ListExpensesUseCase {

    /**
     * @param limit expenses per page, at least 1
     * @param after the page starts right after this position; {@code null} means from the newest expense
     */
    ExpensePage execute(UUID userId, int limit, ExpenseCursor after);
}
