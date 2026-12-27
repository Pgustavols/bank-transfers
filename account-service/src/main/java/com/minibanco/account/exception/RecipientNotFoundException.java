package com.minibanco.account.exception;

/**
 * Nenhuma conta encontrada para a chave de transferencia informada.
 * Mapeada para HTTP 404.
 */
public class RecipientNotFoundException extends RuntimeException {

    public RecipientNotFoundException() {
        super("No account found for the provided transfer key");
    }
}
