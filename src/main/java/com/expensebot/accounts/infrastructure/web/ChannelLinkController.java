package com.expensebot.accounts.infrastructure.web;

import com.expensebot.accounts.Channel;
import com.expensebot.accounts.GetChannelLinkStatusUseCase;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/channel-links")
public class ChannelLinkController {
    private final GetChannelLinkStatusUseCase getChannelLinkStatus;

    public ChannelLinkController(GetChannelLinkStatusUseCase getChannelLinkStatus) {
        this.getChannelLinkStatus = getChannelLinkStatus;
    }

    /** The status of the user in the token: there is no user id in the URL, so nobody can ask about someone else. */
    @GetMapping
    public ChannelLinksResponse status(@AuthenticationPrincipal Jwt jwt) {
        // UserProvisioningFilter has already rejected any token whose subject is not a UUID.
        UUID userId = UUID.fromString(jwt.getSubject());
        boolean telegramLinked = getChannelLinkStatus.execute(userId, Channel.TELEGRAM);
        return new ChannelLinksResponse(new ChannelLinksResponse.LinkStatus(telegramLinked));
    }
}
