package com.expensebot.expenses.application;

import com.expensebot.expenses.Granularity;
import com.expensebot.expenses.InvalidPeriodException;
import com.expensebot.expenses.PeriodTotal;
import com.expensebot.expenses.SpendingOverTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("mocks")
class GetSpendingOverTimeServiceTest {
    private static final ZoneId BUENOS_AIRES = ZoneId.of("America/Argentina/Buenos_Aires");
    // Noon in Buenos Aires on December 17th.
    private static final Instant DECEMBER_17 = Instant.parse("2026-12-17T15:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);
    private static final LocalDate DECEMBER_1 = LocalDate.of(2026, 12, 1);

    @Mock
    private ExpenseRepository expenseRepository;

    private final UUID userId = UUID.randomUUID();

    private GetSpendingOverTimeService service() {
        return new GetSpendingOverTimeService(expenseRepository, Clock.fixed(DECEMBER_17, ZoneOffset.UTC),
                BUENOS_AIRES, "ARS");
    }

    private static PeriodSpending spending(LocalDate start, String total, long count) {
        return new PeriodSpending(start, new BigDecimal(total).setScale(2), count);
    }

    @Test
    void givesOnePointPerDayWithZeroForTheDaysWithoutSpending() {
        when(expenseRepository.sumByPeriod(userId, DECEMBER_1, TODAY, Granularity.DAY, null)).thenReturn(List.of(
                spending(LocalDate.of(2026, 12, 2), "12000", 2),
                spending(LocalDate.of(2026, 12, 8), "15000", 3)));

        SpendingOverTime spending = service().execute(userId, DECEMBER_1, TODAY, Granularity.DAY, null);

        assertThat(spending.from()).isEqualTo(DECEMBER_1);
        assertThat(spending.to()).isEqualTo(TODAY);
        assertThat(spending.currency()).isEqualTo("ARS");
        assertThat(spending.granularity()).isEqualTo(Granularity.DAY);
        assertThat(spending.total()).isEqualByComparingTo("27000");
        assertThat(spending.count()).isEqualTo(5);
        assertThat(spending.points()).hasSize(17);
        assertThat(spending.points().getFirst().start()).isEqualTo(DECEMBER_1);
        assertThat(spending.points().getLast().start()).isEqualTo(TODAY);
        PeriodTotal december1 = spending.points().getFirst();
        assertThat(december1.total()).isEqualByComparingTo("0");
        assertThat(december1.count()).isZero();
        PeriodTotal december2 = spending.points().get(1);
        assertThat(december2.total()).isEqualByComparingTo("12000");
        assertThat(december2.count()).isEqualTo(2);
    }

    @Test
    void givesOnePointPerMonthWithZeroForTheMonthsWithoutSpending() {
        LocalDate july1 = LocalDate.of(2026, 7, 1);
        when(expenseRepository.sumByPeriod(userId, july1, TODAY, Granularity.MONTH, null)).thenReturn(List.of(
                spending(july1, "70000", 13),
                spending(DECEMBER_1, "58000", 11)));

        SpendingOverTime spending = service().execute(userId, july1, null, Granularity.MONTH, null);

        assertThat(spending.points()).extracting(PeriodTotal::start).containsExactly(
                july1, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 9, 1), LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 11, 1), DECEMBER_1);
        assertThat(spending.points()).extracting(PeriodTotal::count).containsExactly(13L, 0L, 0L, 0L, 0L, 11L);
        assertThat(spending.total()).isEqualByComparingTo("128000");
        assertThat(spending.count()).isEqualTo(24);
    }

    @Test
    void aMonthCutByThePeriodStartsOnItsFirstDayButOnlyAddsTheDaysInside() {
        LocalDate december10 = LocalDate.of(2026, 12, 10);
        when(expenseRepository.sumByPeriod(userId, december10, TODAY, Granularity.MONTH, null))
                .thenReturn(List.of(spending(DECEMBER_1, "9000", 2)));

        SpendingOverTime spending = service().execute(userId, december10, null, Granularity.MONTH, null);

        assertThat(spending.from()).isEqualTo(december10);
        assertThat(spending.points()).extracting(PeriodTotal::start).containsExactly(DECEMBER_1);
        assertThat(spending.total()).isEqualByComparingTo("9000");
    }

    @Test
    void takesTheCurrentMonthUntilTodayWhenNoPeriodIsGiven() {
        service().execute(userId, null, null, Granularity.DAY, null);

        verify(expenseRepository).sumByPeriod(userId, DECEMBER_1, TODAY, Granularity.DAY, null);
    }

    @Test
    void acceptsAYearOfDays() {
        LocalDate aYearAgo = TODAY.minusDays(365);

        SpendingOverTime spending = service().execute(userId, aYearAgo, null, Granularity.DAY, null);

        assertThat(spending.points()).hasSize(366);
    }

    @Test
    void rejectsMoreThan366Points() {
        LocalDate overAYearAgo = TODAY.minusDays(366);

        assertThatThrownBy(() -> service().execute(userId, overAYearAgo, null, Granularity.DAY, null))
                .isInstanceOf(InvalidPeriodException.class)
                .hasMessage("The period has more than 366 points; use a shorter period or a larger granularity");
        verifyNoInteractions(expenseRepository);
    }

    @Test
    void rejectsAnInvalidPeriodLikeTheOtherReports() {
        LocalDate december18 = TODAY.plusDays(1);

        assertThatThrownBy(() -> service().execute(userId, december18, null, Granularity.DAY, null))
                .isInstanceOf(InvalidPeriodException.class)
                .hasMessage("The period starts after today");
        verifyNoInteractions(expenseRepository);
    }

    @Test
    void leavesOutTheExcludedCategory() {
        UUID housing = UUID.randomUUID();

        service().execute(userId, DECEMBER_1, TODAY, Granularity.DAY, housing);

        verify(expenseRepository).sumByPeriod(userId, DECEMBER_1, TODAY, Granularity.DAY, housing);
    }
}
