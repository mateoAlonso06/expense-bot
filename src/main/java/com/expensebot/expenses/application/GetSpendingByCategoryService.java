package com.expensebot.expenses.application;

import com.expensebot.expenses.GetSpendingByCategoryUseCase;
import com.expensebot.expenses.SpendingByCategory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class GetSpendingByCategoryService implements GetSpendingByCategoryUseCase {
    private final ExpenseRepository expenseRepository;
    private final Clock clock;
    private final ZoneId zone;
    private final String currency;

    public GetSpendingByCategoryService(ExpenseRepository expenseRepository,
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
    public SpendingByCategory execute(UUID userId, LocalDate from, LocalDate to) {
        Objects.requireNonNull(userId, "User id is required");
        // "Today" is the user's day, not the server's: in Buenos Aires the day starts 3 hours after UTC.
        LocalDate today = LocalDate.now(clock.withZone(zone));
        ReportingPeriod period = ReportingPeriod.resolve(from, to, today);

        List<CategorySpending> spending = expenseRepository.sumByCategory(userId, period.start(), period.end());
        CategoryBreakdown breakdown = CategoryBreakdown.of(spending);
        return new SpendingByCategory(period.start(), period.end(), currency, breakdown.total(), breakdown.count(),
                breakdown.byCategory());
    }
}
