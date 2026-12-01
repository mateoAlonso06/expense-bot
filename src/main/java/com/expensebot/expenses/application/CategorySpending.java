package com.expensebot.expenses.application;

import java.math.BigDecimal;
import java.util.UUID;

/** What a user spent in one category over a period: one row of the aggregation the database does. */
public record CategorySpending(UUID categoryId, String name, BigDecimal total, long count) {
}
