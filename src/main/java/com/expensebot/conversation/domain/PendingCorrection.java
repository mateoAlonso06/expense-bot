package com.expensebot.conversation.domain;

import com.expensebot.accounts.Channel;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A correction that named several recent expenses, waiting for the user to say which one. It keeps the new values and
 * the numbered options the user was shown; the next message picks one of them. A conversation (a user on a channel)
 * has at most one; a new one replaces it.
 */
@Getter
public class PendingCorrection {
    private final UUID userId;
    private final Channel channel;
    /** The new values; any of them may be null, but not all. */
    private final BigDecimal amount;
    private final String description;
    private final UUID categoryId;
    /** The candidate expenses in the order they were listed: option 1 is the first. */
    private final List<UUID> candidateIds;
    /** The numbered list as the user saw it ("1. yerba amanda · $9.000\n2. ..."). */
    private final String options;
    private final Instant expiresAt;

    private PendingCorrection(UUID userId, Channel channel, BigDecimal amount, String description, UUID categoryId,
                              List<UUID> candidateIds, String options, Instant expiresAt) {
        this.userId = userId;
        this.channel = channel;
        this.amount = amount;
        this.description = description;
        this.categoryId = categoryId;
        this.candidateIds = candidateIds;
        this.options = options;
        this.expiresAt = expiresAt;
    }

    public static PendingCorrection create(UUID userId, Channel channel, BigDecimal amount, String description,
                                           UUID categoryId, List<UUID> candidateIds, String options,
                                           Instant expiresAt) {
        Objects.requireNonNull(userId, "User id is required");
        Objects.requireNonNull(channel, "Channel is required");
        Objects.requireNonNull(candidateIds, "Candidate ids are required");
        Objects.requireNonNull(options, "Options are required");
        Objects.requireNonNull(expiresAt, "Expiry is required");
        if (amount == null && description == null && categoryId == null) {
            throw new IllegalArgumentException("A correction must change at least one value");
        }
        List<UUID> candidates = List.copyOf(candidateIds);
        if (candidates.size() < 2 || candidates.stream().distinct().count() != candidates.size()) {
            throw new IllegalArgumentException("A pending correction needs two or more distinct candidates");
        }
        if (options.isBlank()) {
            throw new IllegalArgumentException("Options must not be blank");
        }
        return new PendingCorrection(userId, channel, amount, description, categoryId, candidates, options,
                expiresAt);
    }

    /** Rebuilds one already stored: no validation. */
    public static PendingCorrection restore(UUID userId, Channel channel, BigDecimal amount, String description,
                                            UUID categoryId, List<UUID> candidateIds, String options,
                                            Instant expiresAt) {
        return new PendingCorrection(userId, channel, amount, description, categoryId, List.copyOf(candidateIds),
                options, expiresAt);
    }

    /** The expense behind option {@code number} (1 is the first); empty when there is no such option. */
    public Optional<UUID> candidateAt(int number) {
        if (number < 1 || number > candidateIds.size()) {
            return Optional.empty();
        }
        return Optional.of(candidateIds.get(number - 1));
    }

    /** Expiry is exclusive: at {@code expiresAt} the correction no longer counts. */
    public boolean isExpiredAt(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
