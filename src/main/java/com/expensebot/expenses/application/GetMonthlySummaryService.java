package com.expensebot.expenses.application;

import com.expensebot.expenses.FutureMonthException;
import com.expensebot.expenses.GetMonthlySummaryUseCase;
import com.expensebot.expenses.MonthlySummary;
import com.expensebot.expenses.MonthlySummary.CategoryTotal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class GetMonthlySummaryService implements GetMonthlySummaryUseCase {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal NO_AMOUNT = BigDecimal.ZERO.setScale(2);

    private final ExpenseRepository expenseRepository;
    private final Clock clock;
    private final ZoneId zone;
    private final String currency;

    public GetMonthlySummaryService(ExpenseRepository expenseRepository,
                                    Clock clock,
                                    @Value("${expenses.time-zone:America/Argentina/Buenos_Aires}") ZoneId zone,
                                    @Value("${expenses.currency:ARS}") String currency) {
        this.expenseRepository = expenseRepository;
        this.clock = clock;
        this.zone = zone;
        this.currency = currency;
    }

    @Override
    @Transactional(readOnly = true)
    public MonthlySummary execute(UUID userId, YearMonth month) {
        Objects.requireNonNull(userId, "User id is required");
        // "Today" is the user's day, not the server's: in Buenos Aires the month starts 3 hours after UTC.
        LocalDate today = LocalDate.now(clock.withZone(zone));
        YearMonth currentMonth = YearMonth.from(today);
        YearMonth summarized = month != null ? month : currentMonth;
        if (summarized.isAfter(currentMonth)) {
            throw new FutureMonthException(summarized);
        }

        List<CategorySpending> spending =
                expenseRepository.sumByCategory(userId, summarized.atDay(1), summarized.atEndOfMonth());
        BigDecimal total = spending.stream()
                .map(CategorySpending::total)
                .reduce(NO_AMOUNT, BigDecimal::add);

        long count = spending.stream().mapToLong(CategorySpending::count).sum();
        int days = summarized.equals(currentMonth) ? today.getDayOfMonth() : summarized.lengthOfMonth();

        // Sort by total amount, then by name, and compute the share of each category in the month total.
        List<CategoryTotal> byCategory = spending.stream()
                .sorted(Comparator.comparing(CategorySpending::total).reversed().thenComparing(CategorySpending::name))
                .map(category -> new CategoryTotal(category.categoryId(), category.name(), category.total(),
                        category.count(), share(category.total(), total)))
                .toList();

        return new MonthlySummary(summarized, currency, total, count,
                total.divide(BigDecimal.valueOf(days), 2, RoundingMode.HALF_UP), byCategory);
    }

    /**
     * Percentage of the month total, one decimal. The total is never zero: this runs only for categories with
     * spending, and the table only accepts amounts above zero.
     */
    private static BigDecimal share(BigDecimal part, BigDecimal total) {
        return part.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP);
    }
}
