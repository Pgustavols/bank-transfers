package com.minibanco.account.api.dto;

import com.minibanco.account.domain.Transfer;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Resposta da transferencia concluida.
 */
public record TransferResponse(
        Long id,
        Long fromAccountId,
        Long toAccountId,
        BigDecimal amount,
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
