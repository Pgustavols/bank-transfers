package com.minibanco.account.api.dto;

import com.minibanco.account.domain.Transfer;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Resposta da transferencia concluida.
 */
public record TransferResponse(
        @Schema(description = "Identificador da transferencia", example = "1")
        Long id,

        @Schema(description = "Conta debitada", example = "1")
        Long fromAccountId,

        @Schema(description = "Conta creditada", example = "2")
        Long toAccountId,

        @Schema(description = "Valor transferido", example = "30.00")
        BigDecimal amount,

        @Schema(description = "Data da transferencia (UTC)", example = "2026-12-08T19:39:35Z")
        Instant createdAt) {

    public static TransferResponse from(Transfer transfer) {
        return new TransferResponse(
                transfer.getId(),
                transfer.getFromAccountId(),
                transfer.getToAccountId(),
                transfer.getAmount(),
                transfer.getCreatedAt());
    }
}
