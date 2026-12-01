package com.expensebot.expenses.application;

import com.expensebot.expenses.FutureMonthException;
import com.expensebot.expenses.MonthlySummary;
import com.expensebot.expenses.MonthlySummary.CategoryTotal;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("mocks")
class GetMonthlySummaryServiceTest {
    private static final ZoneId BUENOS_AIRES = ZoneId.of("America/Argentina/Buenos_Aires");
    // Noon in Buenos Aires on the 17th: day 17 of a 30-day month.
    private static final Instant NOVEMBER_17 = Instant.parse("2026-11-17T15:00:00Z");
    private static final YearMonth NOVEMBER = YearMonth.of(2026, 11);

    private static final CategorySpending HOUSING = spending("Vivienda", "450000", 1);
    private static final CategorySpending FOOD = spending("Alimentación", "182340", 19);
    private static final CategorySpending SERVICES = spending("Servicios", "61210", 4);
    private static final CategorySpending TRANSPORT = spending("Transporte", "46800", 11);
    private static final CategorySpending LEISURE = spending("Ocio", "38400", 5);
    private static final CategorySpending HEALTH = spending("Salud", "21950", 3);
    private static final CategorySpending OTHER = spending("Otros", "12300", 4);

    @Mock
    private ExpenseRepository expenseRepository;

    private final UUID userId = UUID.randomUUID();

    private GetMonthlySummaryService serviceAt(Instant now) {
        return new GetMonthlySummaryService(expenseRepository, Clock.fixed(now, ZoneOffset.UTC), BUENOS_AIRES, "ARS");
    }

    private static CategorySpending spending(String name, String total, long count) {
        return new CategorySpending(UUID.randomUUID(), name, new BigDecimal(total).setScale(2), count);
    }

    @Test
    void addsUpTheMonthAndAveragesItOverTheDaysSoFar() {
        when(expenseRepository.sumByCategory(userId, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)))
                .thenReturn(List.of(OTHER, FOOD, HOUSING, LEISURE, SERVICES, HEALTH, TRANSPORT));

        MonthlySummary summary = serviceAt(NOVEMBER_17).execute(userId, NOVEMBER);

        assertThat(summary.month()).isEqualTo(NOVEMBER);
        assertThat(summary.currency()).isEqualTo("ARS");
        assertThat(summary.total()).isEqualByComparingTo("813000");
        assertThat(summary.count()).isEqualTo(47);
        // 813000 / 17 days so far
        assertThat(summary.dailyAverage()).isEqualByComparingTo("47823.53");
    }

    @Test
    void listsTheCategoriesFromTheHighestTotalWithTheirShareOfTheMonth() {
        when(expenseRepository.sumByCategory(any(), any(), any()))
                .thenReturn(List.of(OTHER, FOOD, HOUSING, LEISURE, SERVICES, HEALTH, TRANSPORT));

        List<CategoryTotal> byCategory = serviceAt(NOVEMBER_17).execute(userId, NOVEMBER).byCategory();

        assertThat(byCategory).extracting(CategoryTotal::name).containsExactly(
                "Vivienda", "Alimentación", "Servicios", "Transporte", "Ocio", "Salud", "Otros");
        CategoryTotal housing = byCategory.getFirst();
        assertThat(housing.categoryId()).isEqualTo(HOUSING.categoryId());
        assertThat(housing.total()).isEqualByComparingTo("450000");
        assertThat(housing.count()).isEqualTo(1);
        // 450000 / 813000 = 55.35...%
        assertThat(housing.share()).isEqualByComparingTo("55.4");
        assertThat(byCategory.getLast().share()).isEqualByComparingTo("1.5");
    }

    @Test
    void summarizesTheCurrentMonthWhenNoneIsGiven() {
        serviceAt(NOVEMBER_17).execute(userId, null);

        verify(expenseRepository).sumByCategory(userId, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
    }

    @Test
    void takesTheCurrentMonthFromTheUsersTimeZone() {
        // 01:30 UTC on December 1st is still November 30th in Buenos Aires.
        MonthlySummary summary = serviceAt(Instant.parse("2026-12-01T01:30:00Z")).execute(userId, null);

        assertThat(summary.month()).isEqualTo(NOVEMBER);
    }

    @Test
    void averagesAPastMonthOverAllItsDays() {
        when(expenseRepository.sumByCategory(userId, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)))
                .thenReturn(List.of(spending("Alimentación", "31000", 10)));

        MonthlySummary summary = serviceAt(NOVEMBER_17).execute(userId, YearMonth.of(2026, 10));

        // 31000 / 31 days
        assertThat(summary.dailyAverage()).isEqualByComparingTo("1000");
    }

    @Test
    void summarizesAMonthWithoutExpensesAsZeros() {
        MonthlySummary summary = serviceAt(NOVEMBER_17).execute(userId, NOVEMBER);

        assertThat(summary.total()).isEqualByComparingTo("0");
        assertThat(summary.count()).isZero();
        assertThat(summary.dailyAverage()).isEqualByComparingTo("0");
        assertThat(summary.byCategory()).isEmpty();
    }

    @Test
    void rejectsAMonthThatHasNotStartedYet() {
        assertThatThrownBy(() -> serviceAt(NOVEMBER_17).execute(userId, YearMonth.of(2026, 12)))
                .isInstanceOf(FutureMonthException.class)
                .hasMessage("Month 2026-12 has not started yet");
        verifyNoInteractions(expenseRepository);
    }
}
