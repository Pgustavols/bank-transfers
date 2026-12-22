package com.minibanco.account.security;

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
}
