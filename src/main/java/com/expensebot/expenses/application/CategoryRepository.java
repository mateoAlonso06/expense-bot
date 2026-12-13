package com.expensebot.expenses.application;

import com.expensebot.expenses.domain.Category;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository {
    List<Category> findAll();

    Optional<Category> findById(UUID id);

    /** The categories with these ids, in one query. An unknown id is simply absent from the result. */
    List<Category> findAllById(Collection<UUID> ids);
}
