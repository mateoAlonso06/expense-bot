package com.expensebot.accounts;

import java.util.UUID;

/**
 * Tells the web panel whether a user has linked a channel, so the link screen can move to "linked" by itself and
 * Settings can show the state. It says nothing else about the channel account.
 */
public interface GetChannelLinkStatusUseCase {

    /** Whether the user has linked an account on that channel. */
    boolean execute(UUID userId, Channel channel);
}
