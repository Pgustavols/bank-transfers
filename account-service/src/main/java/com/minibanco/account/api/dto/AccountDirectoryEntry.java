package com.minibanco.account.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Item do diretorio de contas de outros usuarios.
 *
 * <p>So id e titular: o seletor de destino da transferencia nao precisa (e
 * nao deve) expor saldo nem owner_subject de outra pessoa.
 */
public record AccountDirectoryEntry(
        @Schema(description = "Identificador da conta", example = "2")
        Long id,

        @Schema(description = "Nome do titular", example = "Maria Silva")
        String holderName) {
}
