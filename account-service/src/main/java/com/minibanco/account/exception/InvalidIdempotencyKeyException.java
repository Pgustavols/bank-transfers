package com.minibanco.account.exception;

/**
 * O header Idempotency-Key esta ausente, em branco ou maior que o limite.
 * Mapeada para HTTP 400 pelo handler global.
 */
public class InvalidIdempotencyKeyException extends RuntimeException {

    public InvalidIdempotencyKeyException(String message) {
        super(message);
    }
}
