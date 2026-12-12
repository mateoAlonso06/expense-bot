package com.expensebot.conversation.application;

import com.expensebot.accounts.Channel;
import com.expensebot.conversation.domain.PendingCorrection;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Keeps one pending correction per conversation, as the database does with its primary key. */
class InMemoryPendingCorrectionRepository implements PendingCorrectionRepository {
    private final Map<String, PendingCorrection> byConversation = new HashMap<>();

    @Override
    public void save(PendingCorrection correction) {
        byConversation.put(key(correction.getUserId(), correction.getChannel()), correction);
    }

    @Override
    public Optional<PendingCorrection> find(UUID userId, Channel channel) {
        return Optional.ofNullable(byConversation.get(key(userId, channel)));
    }

    @Override
    public void delete(UUID userId, Channel channel) {
        byConversation.remove(key(userId, channel));
    }

    private static String key(UUID userId, Channel channel) {
        return userId + "/" + channel;
    }
}
