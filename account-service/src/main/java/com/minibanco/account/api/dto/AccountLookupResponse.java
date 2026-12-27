package com.minibanco.account.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Destinatario retornado pela busca pontual por chave de transferencia.
 *
 * <p>Expoe apenas id e titular: saldo e owner_subject nunca saem na busca.
 */
public record AccountLookupResponse(
        @Schema(description = "Identificador da conta", example = "2")
        Long id,

        @Schema(description = "Nome do titular", example = "Maria Silva")
        String holderName) {
}
