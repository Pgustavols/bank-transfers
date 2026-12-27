package com.minibanco.account.security;

import com.minibanco.account.domain.Account;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JwtCurrentUserTest {

    private final JwtCurrentUser currentUser = new JwtCurrentUser();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldTruncateDisplayNameToMaxHolderNameLength() {
        String longName = "A".repeat(150);
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("user-123")
                .claim("name", longName)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));

        String displayName = currentUser.displayName();

        assertEquals(Account.MAX_HOLDER_NAME_LENGTH, displayName.length());
        assertEquals("A".repeat(Account.MAX_HOLDER_NAME_LENGTH), displayName);
    }

    @Test
    void shouldPreferEmailAsNormalizedTransferKey() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("user-123")
                .claim("email", " Maria@Example.COM ")
                .claim("preferred_username", "maria")
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));

        Optional<String> transferKey = currentUser.transferKey();

        assertEquals(Optional.of("maria@example.com"), transferKey);
    }

    @Test
    void shouldFallBackToPreferredUsernameWhenEmailIsMissing() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("user-123")
                .claim("preferred_username", "Maria.Silva")
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));

        Optional<String> transferKey = currentUser.transferKey();

        assertEquals(Optional.of("maria.silva"), transferKey);
    }

    @Test
    void shouldReturnEmptyTransferKeyWhenTokenHasNoKeyClaim() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("user-123")
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));

        assertEquals(Optional.empty(), currentUser.transferKey());
    }
}
