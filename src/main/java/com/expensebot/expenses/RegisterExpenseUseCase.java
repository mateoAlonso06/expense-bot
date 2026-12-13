package com.expensebot.expenses;

import java.util.List;

/**
 * Stores the expenses of one message (usually one), all or none, filling in the category, date and currency the
 * caller did not provide.
 */
public interface RegisterExpenseUseCase {

    /**
     * @return the stored expenses, in the order of the commands
     * @throws UnknownCategoryException if a category does not exist; nothing is stored
     * @throws IllegalArgumentException if there are no commands or an amount is invalid; nothing is stored
     */
    List<RegisteredExpense> execute(List<RegisterExpenseCommand> commands);
}
