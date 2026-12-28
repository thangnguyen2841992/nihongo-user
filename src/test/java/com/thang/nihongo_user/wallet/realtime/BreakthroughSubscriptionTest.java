package com.thang.nihongo_user.wallet.realtime;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BreakthroughSubscriptionTest {
    private final WalletSocketAuthorization authorization = new WalletSocketAuthorization();

    private static Message<?> frame(StompCommand command, String destination) {
        var jwt = Jwt.withTokenValue("t").header("alg", "none").subject("u").claim("type", "access")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        var headers = StompHeaderAccessor.create(command);
        headers.setDestination(destination);
        headers.setUser(new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        headers.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
    }

    @Test void learnersMayListenButNotSend() {
        assertNotNull(authorization.preSend(frame(StompCommand.SUBSCRIBE, "/topic/breakthrough"), null));
        assertThrows(AccessDeniedException.class, () -> authorization.preSend(frame(StompCommand.SEND, "/topic/breakthrough"), null));
        assertThrows(AccessDeniedException.class, () -> authorization.preSend(frame(StompCommand.SUBSCRIBE, "/topic/wallet-admin"), null));
    }
}
