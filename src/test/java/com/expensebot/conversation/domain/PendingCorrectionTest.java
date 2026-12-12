package com.expensebot.conversation.domain;

import com.expensebot.accounts.Channel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
class PendingCorrectionTest {
    private static final UUID USER = UUID.randomUUID();
    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();
    private static final String OPTIONS = "1. yerba amanda · $9.000\n2. yerba playadito · $10.000";
    private static final Instant EXPIRY = Instant.parse("2026-12-11T12:10:00Z");

    private static PendingCorrection withCandidates(List<UUID> candidateIds) {
        return PendingCorrection.create(USER, Channel.TELEGRAM, new BigDecimal("5000"), null, null, candidateIds,
                OPTIONS, EXPIRY);
    }

    @Test
    void optionsAreNumberedFromOneInTheListedOrder() {
        var pending = withCandidates(List.of(FIRST, SECOND));

        assertThat(pending.candidateAt(1)).contains(FIRST);
        assertThat(pending.candidateAt(2)).contains(SECOND);
    }

    @Test
    void aNumberOutsideTheOptionsPicksNothing() {
        var pending = withCandidates(List.of(FIRST, SECOND));

        assertThat(pending.candidateAt(0)).isEmpty();
        assertThat(pending.candidateAt(3)).isEmpty();
    }

    @Test
    void needsTwoOrMoreDistinctCandidates() {
        assertThatThrownBy(() -> withCandidates(List.of(FIRST)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> withCandidates(List.of(FIRST, FIRST)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void mustChangeAtLeastOneValue() {
        assertThatThrownBy(() -> PendingCorrection.create(USER, Channel.TELEGRAM, null, null, null,
                List.of(FIRST, SECOND), OPTIONS, EXPIRY)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void needsTheOptionsTheUserWasShown() {
        assertThatThrownBy(() -> PendingCorrection.create(USER, Channel.TELEGRAM, new BigDecimal("5000"), null,
                null, List.of(FIRST, SECOND), " ", EXPIRY)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void expiresAtItsExpiryInstant() {
        var pending = withCandidates(List.of(FIRST, SECOND));

        assertThat(pending.isExpiredAt(EXPIRY.minusSeconds(1))).isFalse();
        assertThat(pending.isExpiredAt(EXPIRY)).isTrue();
    }
}
