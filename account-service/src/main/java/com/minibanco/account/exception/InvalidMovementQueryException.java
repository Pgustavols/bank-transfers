package com.minibanco.account.exception;

/**
 * Parametros invalidos na consulta paginada de movimentacoes.
 */
public class InvalidMovementQueryException extends RuntimeException {

    public InvalidMovementQueryException(String message) {
        super(message);
    }
}
