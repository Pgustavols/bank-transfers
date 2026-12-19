package com.minibanco.account.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Le o {@code sub} do JWT que o resource server ja validou.
 *
 * <p>No {@code JwtAuthenticationToken}, {@code getName()} devolve o subject.
 */
@Component
public class JwtCurrentUser implements CurrentUser {

    @Override
    public String subject() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new IllegalStateException("authenticated subject is required");
        }
        return authentication.getName();
    }
}
