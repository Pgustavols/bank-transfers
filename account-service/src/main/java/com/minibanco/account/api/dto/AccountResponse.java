package com.minibanco.account.api.dto;

import com.minibanco.account.domain.Account;
import com.minibanco.account.domain.AccountStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Resposta de conta exposta pela API.
 *
 * <p>A entidade JPA nunca sai do service: ela e convertida para este record.
 */
public record AccountResponse(
        @Schema(description = "Identificador da conta", example = "1")
        Long id,

        @Schema(description = "Nome do titular", example = "Paulo Gustavo")
        String holderName,

        @Schema(description = "Subject (sub) do dono no Keycloak",
                example = "f4c2e0a1-8b7d-4e3a-9c21-6d5b4a3e2f10")
        String ownerSubject,

        @Schema(description = "Saldo atual", example = "70.00")
        BigDecimal balance,

        @Schema(description = "Status operacional da conta", example = "ACTIVE")
        AccountStatus status,

        @Schema(description = "Data de criacao (UTC)", example = "2026-12-08T00:09:11Z")
        Instant createdAt) {

    public AccountResponse {
        // Respostas antigas gravadas no idempotency_record nao tinham status.
        status = status == null ? AccountStatus.ACTIVE : status;
    }

    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getHolderName(),
                account.getOwnerSubject(),
                account.getBalance(),
                account.getStatus(),
                account.getCreatedAt());
    }
}
