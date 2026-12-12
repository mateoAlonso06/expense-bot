package com.expensebot.conversation.application;

import com.expensebot.accounts.Channel;
import com.expensebot.conversation.domain.PendingCorrection;

import java.util.Optional;
import java.util.UUID;

public interface PendingCorrectionRepository {

    /** Stores the correction, replacing the one the conversation had, if any. */
    void save(PendingCorrection correction);

    /** The conversation's pending correction, expired or not: the caller decides with the clock. */
    Optional<PendingCorrection> find(UUID userId, Channel channel);

    void delete(UUID userId, Channel channel);
}
