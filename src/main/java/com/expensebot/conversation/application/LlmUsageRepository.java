package com.expensebot.conversation.application;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Counts the messages each user sent to the LLM per period. It only counts: whether the count is over the limit is
 * decided by {@link LlmUsageQuota}.
 */
public interface LlmUsageRepository {

    /**
     * Adds one message to the user's count for the period, atomically even when several messages of the same user are
     * handled at once.
     *
     * @return the count after adding this message
     */
    int increment(UUID userId, LocalDate period);
}
