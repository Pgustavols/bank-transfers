package com.minibanco.account.exception;

/**
 * A chave ja foi usada pelo mesmo usuario com outro corpo/operacao.
 * Mapeada para HTTP 409 pelo handler global.
 */
public class IdempotencyKeyConflictException extends RuntimeException {

    public IdempotencyKeyConflictException() {
        super("Idempotency-Key was already used with a different request");
    }
}
