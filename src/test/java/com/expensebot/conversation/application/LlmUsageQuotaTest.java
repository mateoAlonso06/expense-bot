package com.expensebot.conversation.application;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
class LlmUsageQuotaTest {
    private static final ZoneId BUENOS_AIRES = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final UUID USER_ID = UUID.randomUUID();

    /** Counts in memory; the real adapter does the same with one atomic statement. */
    private static final class InMemoryLlmUsage implements LlmUsageRepository {
        private final Map<String, Integer> counts = new HashMap<>();

        @Override
        public int increment(UUID userId, LocalDate period) {
            return counts.merge(userId + "/" + period, 1, Integer::sum);
        }
    }

    private final InMemoryLlmUsage usage = new InMemoryLlmUsage();
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    private LlmUsageQuota quotaAt(String instant, int dailyLimit) {
        return new LlmUsageQuota(usage, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC), dailyLimit, BUENOS_AIRES,
                meterRegistry);
    }

    @Test
    void allowsMessagesUpToTheLimitAndRejectsTheNextOne() {
        LlmUsageQuota quota = quotaAt("2026-12-08T15:00:00Z", 2);

        assertThat(quota.tryConsume(USER_ID)).isTrue();
        assertThat(quota.tryConsume(USER_ID)).isTrue();
        assertThat(quota.tryConsume(USER_ID)).isFalse();
    }

    @Test
    void eachUserHasTheirOwnQuota() {
        LlmUsageQuota quota = quotaAt("2026-12-08T15:00:00Z", 1);
        quota.tryConsume(USER_ID);

        assertThat(quota.tryConsume(UUID.randomUUID())).isTrue();
    }

    @Test
    void theQuotaRenewsAtMidnightInTheConfiguredZone() {
        // 02:30 UTC on the 9th is still 23:30 on the 8th in Buenos Aires (UTC-3): same day as the afternoon.
        quotaAt("2026-12-08T15:00:00Z", 1).tryConsume(USER_ID);
        assertThat(quotaAt("2026-12-09T02:30:00Z", 1).tryConsume(USER_ID)).isFalse();

        // 03:30 UTC on the 9th is 00:30 on the 9th in Buenos Aires: a new day.
        assertThat(quotaAt("2026-12-09T03:30:00Z", 1).tryConsume(USER_ID)).isTrue();
    }

    @Test
    void countsOnlyTheRejectedMessages() {
        LlmUsageQuota quota = quotaAt("2026-12-08T15:00:00Z", 1);

        quota.tryConsume(USER_ID);
        quota.tryConsume(USER_ID);
        quota.tryConsume(USER_ID);

        assertThat(meterRegistry.counter("expensebot.llm.quota.rejected").count()).isEqualTo(2);
    }

    @Test
    void rejectsALimitBelowOne() {
        assertThatThrownBy(() -> quotaAt("2026-12-08T15:00:00Z", 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
