package com.expensebot.expenses;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The position of an expense in the history: the last one a page returned, so the next page starts right after it.
 * The date alone would skip the other expenses of that day, so the time it was stored breaks the tie, and then the id.
 * None of the three can be edited, so the position never moves.
 */
public record ExpenseCursor(LocalDate spentOn, Instant createdAt, UUID id) {
}
