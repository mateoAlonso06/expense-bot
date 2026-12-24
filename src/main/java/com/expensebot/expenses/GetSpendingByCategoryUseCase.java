package com.expensebot.expenses;

import java.time.LocalDate;
import java.util.UUID;

/** A user's spending per category over any period (web panel: Análisis). */
public interface GetSpendingByCategoryUseCase {

    /**
     * Both dates are included and refer to the expense date. Without {@code from} and {@code to}, the current month
     * until today; with only {@code to}, from the first day of its month; with only {@code from}, until today. A
     * period that ends after today is cut at today.
     *
     * @throws InvalidPeriodException when {@code from} is after {@code to}, the period starts after today, or a date
     *                                is before year 1
     */
    SpendingByCategory execute(UUID userId, LocalDate from, LocalDate to);
}
