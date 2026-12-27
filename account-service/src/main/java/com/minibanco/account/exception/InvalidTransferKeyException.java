package com.minibanco.account.exception;

/**
 * Chave de transferencia invalida (vazia). Mapeada para HTTP 400.
 */
public class InvalidTransferKeyException extends RuntimeException {

    public InvalidTransferKeyException(String message) {
        super(message);
    }
}
