package com.expensebot.accounts.application;

import com.expensebot.accounts.Channel;
import com.expensebot.accounts.GetChannelLinkStatusUseCase;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class GetChannelLinkStatusService implements GetChannelLinkStatusUseCase {
    private final ChannelIdentityRepository channelIdentityRepository;

    public GetChannelLinkStatusService(ChannelIdentityRepository channelIdentityRepository) {
        this.channelIdentityRepository = channelIdentityRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean execute(UUID userId, Channel channel) {
        return channelIdentityRepository.isLinked(userId, channel);
    }
}
