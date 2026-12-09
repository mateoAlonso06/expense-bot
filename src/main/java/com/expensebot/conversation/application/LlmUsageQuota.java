package com.expensebot.conversation.application;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.UUID;

/**
 * How many messages per day a user may send to the LLM. Every message that is about to reach the LLM takes one unit
 * first, even if the call then fails: a bug that loops is stopped by the same limit. The day is the calendar day in the
 * configured zone, so the quota renews at midnight for the user.
 * <p>
 * The limit is the same for everyone today; plans with different limits (#51) will replace where it comes from.
 * <p>
 * Every rejected message is counted in {@code expensebot.llm.quota.rejected}, with no user tag: one series per user
 * would grow without bound. Who hit the limit is in the log.
 */
@Component
class LlmUsageQuota {
    private final LlmUsageRepository usage;
    private final Clock clock;
    private final int dailyLimit;
    private final ZoneId zone;
    private final Counter rejected;

    LlmUsageQuota(LlmUsageRepository usage,
                  Clock clock,
                  @Value("${conversation.llm-quota.daily-limit:50}") int dailyLimit,
                  @Value("${conversation.llm-quota.time-zone:America/Argentina/Buenos_Aires}") ZoneId zone,
                  MeterRegistry meterRegistry) {
        if (dailyLimit < 1) {
            throw new IllegalArgumentException("The daily limit must be at least 1, was " + dailyLimit);
        }
        this.usage = Objects.requireNonNull(usage, "Usage repository is required");
        this.clock = Objects.requireNonNull(clock, "Clock is required");
        this.dailyLimit = dailyLimit;
        this.zone = Objects.requireNonNull(zone, "Time zone is required");
        this.rejected = Counter.builder("expensebot.llm.quota.rejected")
                .description("Messages not sent to the LLM because the user reached the daily quota")
                .register(meterRegistry);
    }

    /**
     * Takes one unit of today's quota for the user.
     *
     * @return {@code true} if the message may reach the LLM, {@code false} if the user already used today's quota
     */
    boolean tryConsume(UUID userId) {
        Objects.requireNonNull(userId, "User id is required");
        LocalDate today = LocalDate.now(clock.withZone(zone));
        int count = usage.increment(userId, today);
        if (count > dailyLimit) {
            rejected.increment();
            return false;
        }
        return true;
    }

    int dailyLimit() {
        return dailyLimit;
    }
}
