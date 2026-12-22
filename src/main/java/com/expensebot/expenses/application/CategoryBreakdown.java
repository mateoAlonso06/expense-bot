package com.expensebot.expenses.application;

import com.expensebot.expenses.CategoryTotal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

/**
 * The totals of a period computed from the per-category rows the database returns. Every summary goes through here,
 * so they all sort and round the same way.
 *
 * @param byCategory highest total first, then by name
 */
record CategoryBreakdown(BigDecimal total, long count, List<CategoryTotal> byCategory) {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal NO_AMOUNT = BigDecimal.ZERO.setScale(2);

    static CategoryBreakdown of(List<CategorySpending> spending) {
        BigDecimal total = spending.stream()
                .map(CategorySpending::total)
                .reduce(NO_AMOUNT, BigDecimal::add);
        long count = spending.stream().mapToLong(CategorySpending::count).sum();

        // Sort by total amount, then by name, and compute the share of each category in the period total.
        List<CategoryTotal> byCategory = spending.stream()
                .sorted(Comparator.comparing(CategorySpending::total).reversed().thenComparing(CategorySpending::name))
                .map(category -> new CategoryTotal(category.categoryId(), category.name(), category.total(),
                        category.count(), share(category.total(), total)))
                .toList();

        return new CategoryBreakdown(total, count, byCategory);
    }

    /**
     * Percentage of the period total, one decimal. The total is never zero: this runs only for categories with
     * spending, and the table only accepts amounts above zero.
     */
    private static BigDecimal share(BigDecimal part, BigDecimal total) {
        return part.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP);
    }
}
