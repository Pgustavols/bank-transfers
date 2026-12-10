package com.minibanco.account.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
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
        @Schema(description = "Conta que sera debitada", example = "1")
        @NotNull(message = "fromAccountId is required")
        Long fromAccountId,

        @Schema(description = "Conta que sera creditada", example = "2")
        @NotNull(message = "toAccountId is required")
        Long toAccountId,

        @Schema(description = "Valor a transferir", example = "30.00")
        @NotNull(message = "amount is required")
        @Positive(message = "amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "amount must have at most 2 decimal places")
        BigDecimal amount) {
}
