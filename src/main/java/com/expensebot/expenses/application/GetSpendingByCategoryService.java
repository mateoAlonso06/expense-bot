package com.expensebot.expenses.application;

import com.expensebot.expenses.GetSpendingByCategoryUseCase;
import com.expensebot.expenses.InvalidPeriodException;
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
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.withDayOfMonth(1);

        // PostgreSQL stores years before 1 (as BC), but no expense can be dated there.
        if (start.getYear() < 1) {
            throw new InvalidPeriodException("Dates must be from year 1 on");
        }
        // Checked before 'from' against 'to': without 'to', the end is today, and the user never sent a 'to'.
        if (start.isAfter(today)) {
            throw new InvalidPeriodException("The period starts after today");
        }
        if (start.isAfter(end)) {
            throw new InvalidPeriodException("'from' must not be after 'to'");
        }
        LocalDate cutEnd = end.isAfter(today) ? today : end;

        List<CategorySpending> spending = expenseRepository.sumByCategory(userId, start, cutEnd);
        CategoryBreakdown breakdown = CategoryBreakdown.of(spending);
        return new SpendingByCategory(start, cutEnd, currency, breakdown.total(), breakdown.count(),
                breakdown.byCategory());
    }
}
