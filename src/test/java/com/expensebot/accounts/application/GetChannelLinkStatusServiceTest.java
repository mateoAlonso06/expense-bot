package com.expensebot.accounts.application;

import com.expensebot.accounts.Channel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("mocks")
class GetChannelLinkStatusServiceTest {
    @Mock
    private ChannelIdentityRepository channelIdentityRepository;
    @InjectMocks
    private GetChannelLinkStatusService service;

    @Test
    void saysTheChannelIsLinkedWhenTheUserLinkedIt() {
        var userId = UUID.randomUUID();
        when(channelIdentityRepository.isLinked(userId, Channel.TELEGRAM)).thenReturn(true);

        assertThat(service.execute(userId, Channel.TELEGRAM)).isTrue();
    }

    @Test
    void saysTheChannelIsNotLinkedWhenTheUserNeverLinkedIt() {
        var userId = UUID.randomUUID();
        when(channelIdentityRepository.isLinked(userId, Channel.TELEGRAM)).thenReturn(false);

        assertThat(service.execute(userId, Channel.TELEGRAM)).isFalse();
    }
}
