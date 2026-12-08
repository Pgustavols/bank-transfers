package com.minibanco.account.exception;

/**
 * Transferencia invalida por regra de negocio (ex.: origem igual ao destino).
 * Mapeada para HTTP 422.
 */
public class InvalidTransferException extends RuntimeException {

    public InvalidTransferException(String message) {
        super(message);
    }
}
