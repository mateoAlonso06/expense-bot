package com.expensebot.expenses;

import java.time.LocalDate;
import java.util.UUID;

public interface GetSpendingOverTimeUseCase {

    /**
     * A user's spending between two days (both included), one point per day or month. The period follows the same
     * rules as {@link GetSpendingByCategoryUseCase#execute}: the current month until today by default, an end after
     * today cut to today.
     *
     * @throws InvalidPeriodException when the period is invalid or has more than 366 points
     */
    SpendingOverTime execute(UUID userId, LocalDate from, LocalDate to, Granularity granularity);
}
