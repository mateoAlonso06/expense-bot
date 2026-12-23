package com.expensebot.expenses.application;

import com.expensebot.expenses.GetSpendingOverTimeUseCase;
import com.expensebot.expenses.Granularity;
import com.expensebot.expenses.InvalidPeriodException;
import com.expensebot.expenses.PeriodTotal;
import com.expensebot.expenses.SpendingOverTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class GetSpendingOverTimeService implements GetSpendingOverTimeUseCase {
    private static final int MAX_POINTS = 366;
    private static final BigDecimal NO_AMOUNT = BigDecimal.ZERO.setScale(2);

    private final ExpenseRepository expenseRepository;
    private final Clock clock;
    private final ZoneId zone;
    private final String currency;

    public GetSpendingOverTimeService(ExpenseRepository expenseRepository,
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
    public SpendingOverTime execute(UUID userId, LocalDate from, LocalDate to, Granularity granularity,
                                    UUID excludedCategoryId) {
        Objects.requireNonNull(userId, "User id is required");
        Objects.requireNonNull(granularity, "Granularity is required");
        // "Today" is the user's day, not the server's: in Buenos Aires the day starts 3 hours after UTC.
        LocalDate today = LocalDate.now(clock.withZone(zone));
        ReportingPeriod period = ReportingPeriod.resolve(from, to, today);
        List<LocalDate> starts = periodStarts(period, granularity);

        List<PeriodSpending> spending = expenseRepository.sumByPeriod(userId, period.start(), period.end(),
                granularity, excludedCategoryId);
        Map<LocalDate, PeriodSpending> spendingByStart = new HashMap<>();
        for (PeriodSpending row : spending) {
            spendingByStart.put(row.start(), row);
        }

        // The database only returns the periods with spending; the chart needs every one, so the rest are zero.
        List<PeriodTotal> points = new ArrayList<>();
        BigDecimal total = NO_AMOUNT;
        long count = 0;
        for (LocalDate start : starts) {
            PeriodSpending row = spendingByStart.get(start);
            if (row == null) {
                points.add(new PeriodTotal(start, NO_AMOUNT, 0));
            } else {
                points.add(new PeriodTotal(start, row.total(), row.count()));
                total = total.add(row.total());
                count += row.count();
            }
        }
        return new SpendingOverTime(period.start(), period.end(), currency, granularity, total, count, points);
    }

    /**
     * The first day of every day or month the period touches, oldest first. A month cut by the period still starts on
     * its first day, as the database groups it.
     */
    private static List<LocalDate> periodStarts(ReportingPeriod period, Granularity granularity) {
        LocalDate first = switch (granularity) {
            case DAY -> period.start();
            case MONTH -> period.start().withDayOfMonth(1);
        };
        ChronoUnit unit = switch (granularity) {
            case DAY -> ChronoUnit.DAYS;
            case MONTH -> ChronoUnit.MONTHS;
        };
        long pointCount = unit.between(first, period.end()) + 1;
        // A cap keeps one request from building an unbounded response: a year of days, or 30 years of months.
        if (pointCount > MAX_POINTS) {
            throw new InvalidPeriodException("The period has more than " + MAX_POINTS
                    + " points; use a shorter period or a larger granularity");
        }
        List<LocalDate> starts = new ArrayList<>();
        for (long i = 0; i < pointCount; i++) {
            starts.add(first.plus(i, unit));
        }
        return starts;
    }
}
