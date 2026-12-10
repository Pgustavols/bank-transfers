package com.minibanco.account.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Corpo da requisicao de criacao de conta.
 *
 * <p>Record + Bean Validation: o {@code @Valid} no controller dispara estas
 * regras antes do metodo ser executado.
 */
public record CreateAccountRequest(
        @Schema(description = "Nome do titular da conta", example = "Paulo Gustavo", maxLength = 100)
        @NotBlank(message = "holderName is required")
        @Size(max = 100, message = "holderName must have at most 100 characters")
        String holderName) {
}
