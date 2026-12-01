package com.expensebot.expenses.application;

import com.expensebot.expenses.ExpenseCursor;
import com.expensebot.expenses.ExpensePage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("mocks")
class ListExpensesServiceTest {
    private static final LocalDate NOV_13 = LocalDate.of(2026, 11, 13);
    private static final LocalDate NOV_12 = LocalDate.of(2026, 11, 12);
    private static final LocalDate OCT_30 = LocalDate.of(2026, 10, 30);

    private static final ListedExpense BUTCHER = expense("carnicería", "300", NOV_13);
    private static final ListedExpense FUEL = expense("nafta", "200", NOV_13);
    private static final ListedExpense COFFEE = expense("café", "100", NOV_13);
    private static final ListedExpense CINEMA = expense("cine", "400", NOV_12);
    private static final ListedExpense PHARMACY = expense("farmacia", "50", OCT_30);

    @Mock
    private ExpenseRepository expenseRepository;
    @InjectMocks
    private ListExpensesService service;

    private final UUID userId = UUID.randomUUID();

    private static ListedExpense expense(String description, String amount, LocalDate spentOn) {
        var item = new ExpensePage.Item(UUID.randomUUID(), description, UUID.randomUUID(), "Otros",
                new BigDecimal(amount), description, spentOn);
        return new ListedExpense(item, Instant.parse("2026-11-13T15:00:00Z"));
    }

    private static ExpenseCursor positionOf(ListedExpense expense) {
        return new ExpenseCursor(expense.item().spentOn(), expense.createdAt(), expense.item().id());
    }

    @Test
    void isAnEmptyLastPageWithoutExpenses() {
        when(expenseRepository.findPage(userId, null, 3)).thenReturn(List.of());

        assertThat(service.execute(userId, 2, null)).isEqualTo(new ExpensePage(List.of(), null));
        verify(expenseRepository, never()).sumByDay(any(), any(), any());
    }

    @Test
    void isTheLastPageWhenThereAreFewerExpensesThanTheLimit() {
        when(expenseRepository.findPage(userId, null, 3)).thenReturn(List.of(CINEMA));
        when(expenseRepository.sumByDay(userId, NOV_12, NOV_12)).thenReturn(Map.of(NOV_12, new BigDecimal("400")));

        ExpensePage page = service.execute(userId, 2, null);

        assertThat(page.days()).containsExactly(
                new ExpensePage.Day(NOV_12, new BigDecimal("400"), List.of(CINEMA.item())));
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void isTheLastPageWhenTheExpensesFillItExactly() {
        when(expenseRepository.findPage(userId, null, 3)).thenReturn(List.of(COFFEE, CINEMA));
        when(expenseRepository.sumByDay(any(), any(), any())).thenReturn(Map.of());

        ExpensePage page = service.execute(userId, 2, null);

        assertThat(page.days()).flatExtracting(ExpensePage.Day::expenses)
                .containsExactly(COFFEE.item(), CINEMA.item());
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void pointsToTheLastReturnedExpenseWhenThereAreMore() {
        when(expenseRepository.findPage(userId, null, 3)).thenReturn(List.of(BUTCHER, FUEL, CINEMA));
        when(expenseRepository.sumByDay(any(), any(), any())).thenReturn(Map.of());

        ExpensePage page = service.execute(userId, 2, null);

        assertThat(page.days()).flatExtracting(ExpensePage.Day::expenses)
                .containsExactly(BUTCHER.item(), FUEL.item());
        assertThat(page.nextCursor()).isEqualTo(positionOf(FUEL));
    }

    @Test
    void startsRightAfterTheCursor() {
        var after = positionOf(FUEL);
        when(expenseRepository.findPage(userId, after, 3)).thenReturn(List.of());

        service.execute(userId, 2, after);

        verify(expenseRepository).findPage(userId, after, 3);
    }

    @Test
    void groupsTheExpensesByDayKeepingTheOrderAcrossMonths() {
        when(expenseRepository.findPage(userId, null, 11))
                .thenReturn(List.of(BUTCHER, FUEL, COFFEE, CINEMA, PHARMACY));
        when(expenseRepository.sumByDay(userId, OCT_30, NOV_13)).thenReturn(Map.of(
                OCT_30, new BigDecimal("50"), NOV_12, new BigDecimal("400"), NOV_13, new BigDecimal("600")));

        assertThat(service.execute(userId, 10, null).days()).containsExactly(
                new ExpensePage.Day(NOV_13, new BigDecimal("600"),
                        List.of(BUTCHER.item(), FUEL.item(), COFFEE.item())),
                new ExpensePage.Day(NOV_12, new BigDecimal("400"), List.of(CINEMA.item())),
                new ExpensePage.Day(OCT_30, new BigDecimal("50"), List.of(PHARMACY.item())));
    }

    @Test
    void aDaySplitBetweenPagesShowsItsWholeTotalInBoth() {
        when(expenseRepository.findPage(userId, null, 3)).thenReturn(List.of(BUTCHER, FUEL, COFFEE));
        when(expenseRepository.findPage(userId, positionOf(FUEL), 3)).thenReturn(List.of(COFFEE));
        when(expenseRepository.sumByDay(userId, NOV_13, NOV_13)).thenReturn(Map.of(NOV_13, new BigDecimal("600")));

        ExpensePage first = service.execute(userId, 2, null);
        ExpensePage second = service.execute(userId, 2, first.nextCursor());

        assertThat(first.days()).containsExactly(new ExpensePage.Day(NOV_13, new BigDecimal("600"),
                List.of(BUTCHER.item(), FUEL.item())));
        assertThat(second.days()).containsExactly(new ExpensePage.Day(NOV_13, new BigDecimal("600"),
                List.of(COFFEE.item())));
    }
}
