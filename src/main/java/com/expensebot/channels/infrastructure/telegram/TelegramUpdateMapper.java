package com.expensebot.channels.infrastructure.telegram;

import com.expensebot.accounts.Channel;
import com.expensebot.conversation.IncomingMessage;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Translates a Telegram update into the channel-agnostic {@link IncomingMessage}. */
@Component
public class TelegramUpdateMapper {
    /**
     * {@code /start}, optionally addressed to the bot ({@code /start@my_bot}) and followed by the deep link payload.
     * A deep link {@code https://t.me/<bot>?start=<payload>} makes Telegram send {@code /start <payload>} when the user
     * taps "Iniciar"; opening the bot without a link sends a bare {@code /start}.
     */
    private static final Pattern START_COMMAND = Pattern.compile("/start(@\\w+)?(\\s+(?<payload>.*))?", Pattern.DOTALL);

    /**
     * Empty when the update is not a new message from a user (edits, channel posts, no sender...). A message without
     * text (a photo without caption, a sticker, a voice note) is still mapped, with a null text, so the user gets an
     * answer instead of silence.
     */
    public Optional<IncomingMessage> toIncomingMessage(TelegramUpdate update) {
        var message = update.message();
        if (message == null || message.from() == null) {
            return Optional.empty();
        }
        String externalUserId = String.valueOf(message.from().id());
        String eventId = String.valueOf(update.updateId());

        // Commands only travel in `text`: a photo caption that starts with /start is a regular caption.
        if (message.text() != null) {
            Matcher start = START_COMMAND.matcher(message.text().strip());
            if (start.matches()) {
                return Optional.of(new IncomingMessage(Channel.TELEGRAM, externalUserId, eventId,
                        payloadOf(start), null, true));
            }
        }

        // A photo's text travels in `caption`, not in `text`.
        var text = message.text() != null ? message.text() : message.caption();
        return Optional.of(new IncomingMessage(Channel.TELEGRAM, externalUserId, eventId, text, null));
    }

    /** What came after {@code /start}, or null when nothing did. */
    private static String payloadOf(Matcher start) {
        String payload = start.group("payload");
        if (payload == null || payload.isBlank()) {
            return null;
        }
        return payload.strip();
    }
}
