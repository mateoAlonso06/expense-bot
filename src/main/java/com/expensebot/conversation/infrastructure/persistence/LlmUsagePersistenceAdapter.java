package com.expensebot.conversation.infrastructure.persistence;

import com.expensebot.conversation.application.LlmUsageRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.UUID;

@Repository
public class LlmUsagePersistenceAdapter implements LlmUsageRepository {
    private final JdbcClient jdbcClient;

    public LlmUsagePersistenceAdapter(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    // One statement creates the day's row or adds one to it, and returns the new count. PostgreSQL locks the row
    // while it updates it, so two messages of the same user handled at once (two threads or two instances) each get
    // their own count: there is no "read, add one, write" race.
    @Override
    public int increment(UUID userId, LocalDate period) {
        return jdbcClient
                .sql("INSERT INTO llm_usage (user_id, period_start, count) VALUES (:userId, :period, 1) "
                        + "ON CONFLICT (user_id, period_start) DO UPDATE SET "
                        + "count = llm_usage.count + 1, updated_at = now() "
                        + "RETURNING count")
                .param("userId", userId)
                .param("period", period)
                .query(Integer.class)
                .single();
    }
}
