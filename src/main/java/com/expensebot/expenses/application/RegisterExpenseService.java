package com.expensebot.expenses.application;

import com.expensebot.expenses.RegisterExpenseCommand;
import com.expensebot.expenses.RegisterExpenseUseCase;
import com.expensebot.expenses.RegisteredExpense;
import com.expensebot.expenses.UnknownCategoryException;
import com.expensebot.expenses.domain.Category;
import com.expensebot.expenses.domain.Expense;
import com.expensebot.expenses.domain.Money;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RegisterExpenseService implements RegisterExpenseUseCase {
    private final ExpenseRepository expenseRepository;
    private final CategoryRepository categoryRepository;
    private final Clock clock;
    private final ZoneId zone;
    private final Currency currency;

    public RegisterExpenseService(ExpenseRepository expenseRepository,
                                  CategoryRepository categoryRepository,
                                  Clock clock,
                                  @Value("${expenses.time-zone:America/Argentina/Buenos_Aires}") ZoneId zone,
                                  @Value("${expenses.currency:ARS}") String currencyCode) {
        this.expenseRepository = expenseRepository;
        this.categoryRepository = categoryRepository;
        this.clock = clock;
        this.zone = zone;
        this.currency = Currency.getInstance(currencyCode); // a wrong code fails at startup, not on the first expense
    }

    // Every expense is built (and so validated) before the first one is written: a rejected item stops the call
    // with nothing stored. The transaction covers the rest, a database error after some rows were inserted.
    @Override
    @Transactional
    public List<RegisteredExpense> execute(List<RegisterExpenseCommand> commands) {
        Objects.requireNonNull(commands, "Commands are required");
        if (commands.isEmpty()) {
            throw new IllegalArgumentException("At least one expense is required");
        }
        commands.forEach(command -> {
            Objects.requireNonNull(command, "Command is required");
            Objects.requireNonNull(command.amount(), "Amount is required");
        });

        Map<UUID, Category> categories = categoriesOf(commands);
        List<Expense> expenses = commands.stream().map(command -> toExpense(command, categories)).toList();
        expenses.forEach(expenseRepository::save);
        return expenses.stream()
                .map(expense -> toRegisteredExpense(expense, categories.get(expense.getCategoryId())))
                .toList();
    }

    /** Every category the commands use, loaded in one query. */
    private Map<UUID, Category> categoriesOf(List<RegisterExpenseCommand> commands) {
        Set<UUID> ids = commands.stream().map(RegisterExpenseService::categoryIdOf).collect(Collectors.toSet());
        Map<UUID, Category> found = categoryRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
        for (UUID id : ids) {
            if (!found.containsKey(id)) {
                throw new UnknownCategoryException(id);
            }
        }
        return found;
    }

    private static UUID categoryIdOf(RegisterExpenseCommand command) {
        return command.categoryId() != null ? command.categoryId() : Category.OTHER_ID;
    }

    private Expense toExpense(RegisterExpenseCommand command, Map<UUID, Category> categories) {
        Category category = categories.get(categoryIdOf(command));
        LocalDate spentOn = command.spentOn() != null ? command.spentOn() : today();
        return Expense.create(command.userId(), category.getId(), new Money(command.amount(), currency),
                command.description(), spentOn, command.sourceChannel(), command.originalMessage(),
                command.messageRef());
    }

    private static RegisteredExpense toRegisteredExpense(Expense expense, Category category) {
        return new RegisteredExpense(expense.getId(), expense.getMoney().amount(),
                expense.getMoney().currency().getCurrencyCode(), expense.getDescription(), category.getName(),
                expense.getSpentOn(), expense.getMessageRef());
    }

    /** "Today" is the user's calendar day, not UTC's: at 22:00 in Buenos Aires it is already tomorrow in UTC. */
    private LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }
}
