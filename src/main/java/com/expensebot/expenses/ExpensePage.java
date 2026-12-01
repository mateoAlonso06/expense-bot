package com.expensebot.expenses;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A page of a user's expenses, newest first, grouped by day. A page counts expenses, not days, so a day may be split:
 * it then comes in both pages, with the same total.
 *
 * @param nextCursor where the next page starts; {@code null} on the last page
 */
public record ExpensePage(List<Day> days, ExpenseCursor nextCursor) {

    /** @param total everything spent that day, including the expenses that did not fit in this page */
    public record Day(LocalDate date, BigDecimal total, List<Item> expenses) {
    }

    /** @param description may be {@code null}: only the amount is mandatory */
    public record Item(UUID id, String description, UUID categoryId, String categoryName, BigDecimal amount,
                       String originalMessage, LocalDate spentOn) {
    }
}
