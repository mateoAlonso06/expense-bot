package com.expensebot.expenses.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What a user spent in one day or month: one row of the aggregation the database does. Periods without spending have
 * no row.
 */
public record PeriodSpending(LocalDate start, BigDecimal total, long count) {
}
