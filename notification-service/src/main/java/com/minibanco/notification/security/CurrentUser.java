package com.minibanco.notification.security;

/**
 * Subject ({@code sub}) do usuario autenticado.
 *
 * <p>O servico nao depende de como o token foi lido: em producao e o JWT, no
 * teste unitario um mock.
 */
public interface CurrentUser {

    String subject();
}
