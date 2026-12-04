package com.expensebot.channels.infrastructure.telegram;

import com.expensebot.accounts.Channel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class TelegramUpdateMapperTest {
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final TelegramUpdateMapper mapper = new TelegramUpdateMapper();

    private TelegramUpdate parse(String json) {
        return jsonMapper.readValue(json, TelegramUpdate.class);
    }

    @Test
    void mapsATextMessage() {
        var update = parse("""
                {"update_id": 9001,
                 "message": {"message_id": 5, "date": 1700000000,
                             "from": {"id": 42, "is_bot": false, "first_name": "Ana"},
                             "chat": {"id": 42, "type": "private"},
                             "text": "gaste 500 en el super"}}""");

        var result = mapper.toIncomingMessage(update);

        assertThat(result).hasValueSatisfying(message -> {
            assertThat(message.channel()).isEqualTo(Channel.TELEGRAM);
            assertThat(message.externalUserId()).isEqualTo("42");
            assertThat(message.eventId()).isEqualTo("9001");
            assertThat(message.text()).isEqualTo("gaste 500 en el super");
        });
    }

    @Test
    void usesTheCaptionAsTextForAPhoto() {
        var update = parse("""
                {"update_id": 9002,
                 "message": {"message_id": 6, "from": {"id": 42},
                             "photo": [{"file_id": "abc", "file_unique_id": "u", "width": 1, "height": 1}],
                             "caption": "ticket del super"}}""");

        assertThat(mapper.toIncomingMessage(update))
                .hasValueSatisfying(message -> assertThat(message.text()).isEqualTo("ticket del super"));
    }

    @Test
    void ignoresAnUpdateThatIsNotAMessage() {
        var update = parse("""
                {"update_id": 9003, "edited_message": {"message_id": 5, "from": {"id": 42}, "text": "x"}}""");

        assertThat(mapper.toIncomingMessage(update)).isEmpty();
    }

    @Test
    void mapsAMessageWithoutTextOrCaptionSoTheUserGetsAnAnswer() {
        var update = parse("""
                {"update_id": 9004,
                 "message": {"message_id": 7, "from": {"id": 42}, "sticker": {"file_id": "s"}}}""");

        assertThat(mapper.toIncomingMessage(update)).hasValueSatisfying(message -> {
            assertThat(message.eventId()).isEqualTo("9004");
            assertThat(message.text()).isNull();
        });
    }

    @Test
    void mapsAPhotoWithoutCaptionWithNoText() {
        var update = parse("""
                {"update_id": 9006,
                 "message": {"message_id": 9, "from": {"id": 42},
                             "photo": [{"file_id": "abc", "file_unique_id": "u", "width": 1, "height": 1}]}}""");

        assertThat(mapper.toIncomingMessage(update))
                .hasValueSatisfying(message -> assertThat(message.text()).isNull());
    }

    @Test
    void ignoresAMessageWithoutSender() {
        var update = parse("""
                {"update_id": 9005, "message": {"message_id": 8, "text": "hola"}}""");

        assertThat(mapper.toIncomingMessage(update)).isEmpty();
    }

    private TelegramUpdate textMessage(String text) {
        return parse("""
                {"update_id": 9010,
                 "message": {"message_id": 10, "from": {"id": 42}, "text": "%s"}}""".formatted(text));
    }

    @Test
    void turnsADeepLinkStartIntoAConversationStartWithTheCodeAsText() {
        assertThat(mapper.toIncomingMessage(textMessage("/start K7M4-9QXT"))).hasValueSatisfying(message -> {
            assertThat(message.conversationStart()).isTrue();
            assertThat(message.text()).isEqualTo("K7M4-9QXT");
            assertThat(message.eventId()).isEqualTo("9010");
        });
    }

    @Test
    void turnsABareStartIntoAConversationStartWithoutText() {
        assertThat(mapper.toIncomingMessage(textMessage("/start"))).hasValueSatisfying(message -> {
            assertThat(message.conversationStart()).isTrue();
            assertThat(message.text()).isNull();
        });
    }

    @Test
    void acceptsAStartAddressedToTheBot() {
        assertThat(mapper.toIncomingMessage(textMessage("/start@expense_bot K7M4-9QXT")))
                .hasValueSatisfying(message -> {
                    assertThat(message.conversationStart()).isTrue();
                    assertThat(message.text()).isEqualTo("K7M4-9QXT");
                });
    }

    @Test
    void keepsARegularMessageAsWrittenAndNotAsAConversationStart() {
        assertThat(mapper.toIncomingMessage(textMessage("K7M4-9QXT"))).hasValueSatisfying(message -> {
            assertThat(message.conversationStart()).isFalse();
            assertThat(message.text()).isEqualTo("K7M4-9QXT");
        });
    }

    @Test
    void doesNotTakeAnotherCommandThatStartsLikeStartForIt() {
        assertThat(mapper.toIncomingMessage(textMessage("/started 500"))).hasValueSatisfying(message -> {
            assertThat(message.conversationStart()).isFalse();
            assertThat(message.text()).isEqualTo("/started 500");
        });
    }

    @Test
    void readsAPhotoCaptionThatLooksLikeStartAsARegularCaption() {
        var update = parse("""
                {"update_id": 9011,
                 "message": {"message_id": 11, "from": {"id": 42},
                             "photo": [{"file_id": "abc", "file_unique_id": "u", "width": 1, "height": 1}],
                             "caption": "/start K7M4-9QXT"}}""");

        assertThat(mapper.toIncomingMessage(update)).hasValueSatisfying(message -> {
            assertThat(message.conversationStart()).isFalse();
            assertThat(message.text()).isEqualTo("/start K7M4-9QXT");
        });
    }
}
