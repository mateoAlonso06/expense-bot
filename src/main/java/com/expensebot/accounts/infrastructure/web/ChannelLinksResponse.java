package com.expensebot.accounts.infrastructure.web;

/**
 * {@code {"telegram": {"linked": true}}}. One object per channel, so WhatsApp can be added next to Telegram without
 * changing the shape. Only whether the channel is linked: never the account's id or name on that channel.
 */
record ChannelLinksResponse(LinkStatus telegram) {

    record LinkStatus(boolean linked) {
    }
}
