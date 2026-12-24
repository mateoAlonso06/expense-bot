package com.expensebot.expenses;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What a user spent in one category over a period, as the summaries show it.
 *
 * @param share percentage of the period total, one decimal; the shares may add up to 99.9 or 100.1
 */
public record CategoryTotal(UUID categoryId, String name, BigDecimal total, long count, BigDecimal share) {
}
