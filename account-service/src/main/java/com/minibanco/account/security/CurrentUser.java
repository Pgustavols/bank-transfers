package com.minibanco.account.security;

import java.util.Optional;

/**
 * Subject ({@code sub}) do usuario autenticado.
 *
 * <p>A regra de dono fica no servico. Esta interface existe para o servico
 * nao depender de como o token foi lido — em producao e o JWT, no teste um mock.
 */
public interface CurrentUser {

    String subject();

    /**
     * Nome de exibicao do usuario (claim {@code name} do token), usado como
     * titular da conta criada automaticamente no primeiro acesso.
     */
    String displayName();

    /**
     * Chave de transferencia do usuario (claim {@code email} ou, na falta
     * dele, {@code preferred_username}), normalizada. Vazia quando o token
     * nao traz nenhuma das duas claims.
     */
    default Optional<String> transferKey() {
        return Optional.empty();
    }
}
