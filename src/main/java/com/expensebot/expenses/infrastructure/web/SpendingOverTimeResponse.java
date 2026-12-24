package com.expensebot.expenses.infrastructure.web;

import com.expensebot.expenses.PeriodTotal;
import com.expensebot.expenses.SpendingOverTime;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/** {@link SpendingOverTime} with the granularity written as the request takes it ({@code day}, {@code month}). */
record SpendingOverTimeResponse(
        LocalDate from,
        LocalDate to,
        String currency,
        String granularity,
        BigDecimal total,
        long count,
        List<PeriodTotal> points) {

    static SpendingOverTimeResponse from(SpendingOverTime spending) {
        String granularity = spending.granularity().name().toLowerCase(Locale.ROOT);
        return new SpendingOverTimeResponse(spending.from(), spending.to(), spending.currency(), granularity,
                spending.total(), spending.count(), spending.points());
    }
}
