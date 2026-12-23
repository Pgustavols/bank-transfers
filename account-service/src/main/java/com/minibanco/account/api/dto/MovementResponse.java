package com.minibanco.account.api.dto;

import com.minibanco.account.domain.AccountMovement;
import com.minibanco.account.domain.MovementType;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Movimentacao exposta por {@code GET /accounts/{id}/movements}.
 */
public record MovementResponse(
        Long id,
        MovementType type,
        BigDecimal amount,
        Long counterpartyAccountId,
        String counterpartyName,
        Instant createdAt) {

    public static MovementResponse from(AccountMovement movement) {
        return new MovementResponse(
                movement.getId(),
                movement.getType(),
                movement.getAmount(),
                movement.getCounterpartyAccountId(),
                movement.getCounterpartyName(),
                movement.getCreatedAt());
    }
}
