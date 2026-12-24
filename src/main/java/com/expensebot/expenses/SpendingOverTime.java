package com.expensebot.expenses;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A user's spending over a period, split into days or months.
 *
 * @param from     first day of the period, included
 * @param to       last day of the period, included; never after today
 * @param currency ISO 4217 code of every amount; expenses are stored in a single currency
 * @param points   one per day or month of the period, oldest first, including those without spending (as zero)
 */
public record SpendingOverTime(
        LocalDate from,
        LocalDate to,
        String currency,
        Granularity granularity,
        BigDecimal total,
        long count,
        List<PeriodTotal> points) {
}
