package com.minibanco.account.api.dto;

import com.minibanco.account.domain.Account;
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

        @Schema(description = "Saldo atual", example = "70.00")
        BigDecimal balance,

        @Schema(description = "Data de criacao (UTC)", example = "2026-12-08T00:09:11Z")
        Instant createdAt) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getHolderName(),
                account.getBalance(),
                account.getCreatedAt());
    }
}
