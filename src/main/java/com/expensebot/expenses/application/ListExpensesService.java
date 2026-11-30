package com.expensebot.expenses.application;

import com.expensebot.expenses.ExpenseCursor;
import com.expensebot.expenses.ExpensePage;
import com.expensebot.expenses.ListExpensesUseCase;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ListExpensesService implements ListExpensesUseCase {
    private final ExpenseRepository expenseRepository;

    public ListExpensesService(ExpenseRepository expenseRepository) {
        this.expenseRepository = expenseRepository;
    }

    /**
     * Reads one page with at most two queries, however many expenses it has: the expenses themselves and the totals of
     * their days. The cursor of the next page is the position of the last expense returned in this one.
     */
    @Override
    @Transactional(readOnly = true)
    public ExpensePage execute(UUID userId, int limit, ExpenseCursor after) {
        Objects.requireNonNull(userId, "User id is required");
        // One more than the page needs: if it comes, there is another page. It is not returned in this one.
        List<ListedExpense> found = expenseRepository.findPage(userId, after, limit + 1);
        if (found.isEmpty()) {
            return new ExpensePage(List.of(), null);
        }
        boolean hasMore = found.size() > limit;
        List<ListedExpense> page = hasMore ? found.subList(0, limit) : found;
        ExpenseCursor nextCursor = hasMore ? page.getLast().position() : null;
        return new ExpensePage(groupByDay(userId, page), nextCursor);
    }

    /**
     * Puts together the expenses of the same date, in the order they come, and adds the total of each day.
     *
     * @param page the expenses to return, newest first; at least one
     */
    private List<ExpensePage.Day> groupByDay(UUID userId, List<ListedExpense> page) {
        // A LinkedHashMap keeps the days in the order they come: newest first.
        Map<LocalDate, List<ExpensePage.Item>> expensesByDay = page.stream()
                .map(ListedExpense::item)
                .collect(Collectors.groupingBy(ExpensePage.Item::spentOn, LinkedHashMap::new, Collectors.toList()));

        // Not added up from the page: the first or the last day may have more expenses in another page.
        LocalDate oldest = page.getLast().item().spentOn();
        LocalDate newest = page.getFirst().item().spentOn();
        Map<LocalDate, BigDecimal> totals = expenseRepository.sumByDay(userId, oldest, newest);

        return expensesByDay.entrySet().stream()
                .map(day -> new ExpensePage.Day(day.getKey(), totals.get(day.getKey()), day.getValue()))
                .toList();
    }
}
