package com.minibanco.account.api.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/**
 * Corpo da requisicao de transferencia.
 *
 * <p>{@code @Positive} barra zero e negativos antes de chegar ao service;
 * a regra de saldo e de contas diferentes fica no dominio.
 */
public record CreateTransferRequest(
        @NotNull(message = "fromAccountId is required")
        Long fromAccountId,

        @NotNull(message = "toAccountId is required")
        Long toAccountId,

        @NotNull(message = "amount is required")
        @Positive(message = "amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "amount must have at most 2 decimal places")
        BigDecimal amount) {
}
