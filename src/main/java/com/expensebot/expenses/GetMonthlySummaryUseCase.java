package com.expensebot.expenses;

import java.time.YearMonth;
import java.util.UUID;

/** The totals of one month of a user's expenses, ready to show (web panel: Movimientos, Análisis). */
public interface GetMonthlySummaryUseCase {

    /**
     * @param month the month to summarize, by expense date; {@code null} means the current month
     * @throws FutureMonthException when the month has not started yet
     */
    MonthlySummary execute(UUID userId, YearMonth month);
}
