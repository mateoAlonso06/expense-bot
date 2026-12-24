package com.expensebot.expenses;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A user's spending over a period, split by category.
 *
 * @param from       first day of the period, included
 * @param to         last day of the period, included; never after today
 * @param currency   ISO 4217 code of every amount; expenses are stored in a single currency
 * @param byCategory only the categories with spending, highest total first
 */
public record SpendingByCategory(
        LocalDate from,
        LocalDate to,
        String currency,
        BigDecimal total,
        long count,
        List<CategoryTotal> byCategory) {
}
