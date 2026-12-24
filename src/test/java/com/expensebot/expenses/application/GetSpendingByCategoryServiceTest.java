package com.expensebot.expenses.application;

import com.expensebot.expenses.CategoryTotal;
import com.expensebot.expenses.InvalidPeriodException;
import com.expensebot.expenses.SpendingByCategory;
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
class GetSpendingByCategoryServiceTest {
    private static final ZoneId BUENOS_AIRES = ZoneId.of("America/Argentina/Buenos_Aires");
    // Noon in Buenos Aires on December 17th.
    private static final Instant DECEMBER_17 = Instant.parse("2026-12-17T15:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);

    private static final CategorySpending FOOD = spending("Alimentación", "30000", 6);
    private static final CategorySpending TRANSPORT = spending("Transporte", "10000", 2);

    @Mock
    private ExpenseRepository expenseRepository;

    private final UUID userId = UUID.randomUUID();

    private GetSpendingByCategoryService serviceAt(Instant now) {
        return new GetSpendingByCategoryService(expenseRepository, Clock.fixed(now, ZoneOffset.UTC), BUENOS_AIRES,
                "ARS");
    }

    private static CategorySpending spending(String name, String total, long count) {
        return new CategorySpending(UUID.randomUUID(), name, new BigDecimal(total).setScale(2), count);
    }

    @Test
    void addsUpTheRequestedPeriodFromTheHighestCategory() {
        LocalDate from = LocalDate.of(2026, 12, 8);
        LocalDate to = LocalDate.of(2026, 12, 14);
        when(expenseRepository.sumByCategory(userId, from, to)).thenReturn(List.of(TRANSPORT, FOOD));

        SpendingByCategory spending = serviceAt(DECEMBER_17).execute(userId, from, to);

        assertThat(spending.from()).isEqualTo(from);
        assertThat(spending.to()).isEqualTo(to);
        assertThat(spending.currency()).isEqualTo("ARS");
        assertThat(spending.total()).isEqualByComparingTo("40000");
        assertThat(spending.count()).isEqualTo(8);
        assertThat(spending.byCategory()).extracting(CategoryTotal::name)
                .containsExactly("Alimentación", "Transporte");
        CategoryTotal food = spending.byCategory().getFirst();
        assertThat(food.categoryId()).isEqualTo(FOOD.categoryId());
        assertThat(food.total()).isEqualByComparingTo("30000");
        assertThat(food.count()).isEqualTo(6);
        assertThat(food.share()).isEqualByComparingTo("75.0");
    }

    @Test
    void takesTheCurrentMonthUntilTodayWhenNoPeriodIsGiven() {
        SpendingByCategory spending = serviceAt(DECEMBER_17).execute(userId, null, null);

        verify(expenseRepository).sumByCategory(userId, LocalDate.of(2026, 12, 1), TODAY);
        assertThat(spending.from()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(spending.to()).isEqualTo(TODAY);
    }

    @Test
    void takesTodayFromTheUsersTimeZone() {
        // 01:30 UTC on December 1st is still November 30th in Buenos Aires.
        SpendingByCategory spending = serviceAt(Instant.parse("2026-12-01T01:30:00Z")).execute(userId, null, null);

        assertThat(spending.from()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(spending.to()).isEqualTo(LocalDate.of(2026, 11, 30));
    }

    @Test
    void startsOnTheFirstDayOfTheMonthOfToWhenOnlyToIsGiven() {
        serviceAt(DECEMBER_17).execute(userId, null, LocalDate.of(2026, 10, 20));

        verify(expenseRepository).sumByCategory(userId, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20));
    }

    @Test
    void endsTodayWhenOnlyFromIsGiven() {
        serviceAt(DECEMBER_17).execute(userId, LocalDate.of(2026, 9, 1), null);

        verify(expenseRepository).sumByCategory(userId, LocalDate.of(2026, 9, 1), TODAY);
    }

    @Test
    void cutsAPeriodThatEndsInTheFutureAtToday() {
        SpendingByCategory spending =
                serviceAt(DECEMBER_17).execute(userId, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        verify(expenseRepository).sumByCategory(userId, LocalDate.of(2026, 12, 1), TODAY);
        assertThat(spending.to()).isEqualTo(TODAY);
    }

    @Test
    void summarizesAPeriodWithoutExpensesAsZeros() {
        SpendingByCategory spending = serviceAt(DECEMBER_17).execute(userId, null, null);

        assertThat(spending.total()).isEqualByComparingTo("0");
        assertThat(spending.count()).isZero();
        assertThat(spending.byCategory()).isEmpty();
    }

    @Test
    void rejectsAPeriodThatStartsAfterItEnds() {
        assertThatThrownBy(() -> serviceAt(DECEMBER_17)
                .execute(userId, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 5)))
                .isInstanceOf(InvalidPeriodException.class)
                .hasMessage("'from' must not be after 'to'");
        verifyNoInteractions(expenseRepository);
    }

    @Test
    void rejectsAPeriodThatStartsAfterToday() {
        assertThatThrownBy(() -> serviceAt(DECEMBER_17).execute(userId, LocalDate.of(2026, 12, 18), null))
                .isInstanceOf(InvalidPeriodException.class)
                .hasMessage("The period starts after today");
        verifyNoInteractions(expenseRepository);
    }

    @Test
    void rejectsAYearTheDatabaseCannotStore() {
        assertThatThrownBy(() -> serviceAt(DECEMBER_17).execute(userId, LocalDate.of(-5000, 1, 1), null))
                .isInstanceOf(InvalidPeriodException.class)
                .hasMessage("Dates must be from year 1 on");
        verifyNoInteractions(expenseRepository);
    }
}
