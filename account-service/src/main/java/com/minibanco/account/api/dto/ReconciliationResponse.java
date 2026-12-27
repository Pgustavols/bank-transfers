package com.minibanco.account.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Resultado da conciliacao de uma conta: saldo materializado x soma do ledger.
 */
public record ReconciliationResponse(
        @Schema(description = "Conta conferida", example = "1")
        Long accountId,

        @Schema(description = "Saldo atual na tabela account", example = "70.00")
        BigDecimal accountBalance,

        @Schema(description = "Soma dos lancamentos imutaveis do ledger", example = "70.00")
        BigDecimal ledgerBalance,

        @Schema(description = "Indica se saldo da conta e ledger conferem", example = "true")
        boolean consistent,

        @Schema(description = "Quantidade de lancamentos da conta no ledger", example = "4")
        long entryCount,

        @Schema(description = "Momento da conferencia (UTC)", example = "2026-12-27T18:00:00Z")
        Instant checkedAt) {
}
