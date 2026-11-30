package com.expensebot.expenses;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * The totals of one month of a user's expenses. Every number is computed here, so every screen shows the same ones.
 *
 * @param currency     ISO 4217 code of every amount; expenses are stored in a single currency
 * @param dailyAverage total divided by the days of the month so far (the current month) or all of them (a past month)
 * @param byCategory   only the categories with spending, highest total first
 */
public record MonthlySummary(
        YearMonth month,
        String currency,
        BigDecimal total,
        long count,
        BigDecimal dailyAverage,
        List<CategoryTotal> byCategory) {

    /** @param share percentage of the month total, one decimal; the shares may add up to 99.9 or 100.1 */
    public record CategoryTotal(UUID categoryId, String name, BigDecimal total, long count, BigDecimal share) {
    }
}
