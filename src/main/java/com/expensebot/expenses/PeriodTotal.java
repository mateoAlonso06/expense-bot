package com.expensebot.expenses;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What a user spent in one period of a report over time: one bar of the chart.
 *
 * @param start first day of the period (the day itself, or the first day of the month), even when the report starts
 *              later; only the days inside the report are added
 */
public record PeriodTotal(LocalDate start, BigDecimal total, long count) {
}
