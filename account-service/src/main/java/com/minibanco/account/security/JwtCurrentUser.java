package com.minibanco.account.security;

import com.minibanco.account.domain.Account;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Le os dados do JWT que o resource server ja validou.
 *
 * <p>No {@code JwtAuthenticationToken}, {@code getName()} devolve o subject.
 */
@Component
public class JwtCurrentUser implements CurrentUser {

    @Override
    public String subject() {
        Authentication authentication = authenticated();
        return authentication.getName();
    }

    /**
     * O Keycloak envia o nome completo no claim {@code name}. Se ele nao vier
     * (token sem o scope profile), tenta given/family name e, por fim, o
     * username — nunca deixa o titular vazio nem acima do limite da coluna.
     */
    @Override
    public String displayName() {
        Authentication authentication = authenticated();
        String resolved = resolveDisplayName(authentication);
        if (resolved.length() > Account.MAX_HOLDER_NAME_LENGTH) {
            return resolved.substring(0, Account.MAX_HOLDER_NAME_LENGTH);
        }
        return resolved;
    }

    private static String resolveDisplayName(Authentication authentication) {
        if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
            String name = claim(jwtAuthentication, "name");
            if (name != null) {
                return name;
            }
            String givenName = claim(jwtAuthentication, "given_name");
            String familyName = claim(jwtAuthentication, "family_name");
            if (givenName != null || familyName != null) {
                return ((givenName == null ? "" : givenName) + " "
                        + (familyName == null ? "" : familyName)).trim();
            }
            String preferredUsername = claim(jwtAuthentication, "preferred_username");
            if (preferredUsername != null) {
                return preferredUsername;
            }
        }
        return authentication.getName();
    }

    /**
     * Prefere o claim {@code email} (unico no Keycloak) e cai para
     * {@code preferred_username} quando o token nao traz e-mail. O valor e
     * normalizado para a busca pontual por chave ser previsivel.
     */
    @Override
    public Optional<String> transferKey() {
        Authentication authentication = authenticated();
        if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
            String email = claim(jwtAuthentication, "email");
            if (email != null) {
                return Optional.ofNullable(Account.normalizeTransferKey(email));
            }
            String preferredUsername = claim(jwtAuthentication, "preferred_username");
            if (preferredUsername != null) {
                return Optional.ofNullable(Account.normalizeTransferKey(preferredUsername));
            }
        }
        return Optional.empty();
    }

    private static Authentication authenticated() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new IllegalStateException("authenticated subject is required");
        }
        return authentication;
    }

    private static String claim(JwtAuthenticationToken authentication, String claimName) {
        String value = authentication.getToken().getClaimAsString(claimName);
        return value == null || value.isBlank() ? null : value.trim();
    }
}
