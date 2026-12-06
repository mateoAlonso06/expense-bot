package com.expensebot.conversation;

import com.expensebot.accounts.Channel;

import java.util.List;
import java.util.Objects;

/**
 * A message received from any channel, free of channel-specific types.
 *
 * @param eventId           delivery id, unique across the whole channel (used to ignore redeliveries)
 * @param text              null or blank when the message has no text: it only carries attachments, or content the
 *                          channel adapter does not read (yet), such as a sticker or a photo not downloaded. Such a
 *                          message still reaches the application, so the user gets a reply instead of silence.
 * @param conversationStart the user opened the conversation with the bot rather than writing to it (Telegram's
 *                          {@code /start}). The channel's own command syntax is removed: {@code text} only holds what
 *                          came with it, such as a link code from a deep link, or null.
 */
public record IncomingMessage(
        Channel channel,
        String externalUserId,
        String eventId,
        String text,
        List<Attachment> attachments,
        boolean conversationStart) {

    public IncomingMessage {
        Objects.requireNonNull(channel, "Channel is required");
        Objects.requireNonNull(externalUserId, "External user id is required");
        Objects.requireNonNull(eventId, "Event id is required");
        if (externalUserId.isBlank() || eventId.isBlank()) {
            throw new IllegalArgumentException("External user id and event id must not be blank");
        }
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
    }

    /** A message the user wrote, which is every message except a conversation start. */
    public IncomingMessage(Channel channel, String externalUserId, String eventId, String text,
                           List<Attachment> attachments) {
        this(channel, externalUserId, eventId, text, attachments, false);
    }
}
