package com.minibanco.account.api;

import com.minibanco.account.api.dto.CreateTransferRequest;
import com.minibanco.account.api.dto.TransferResponse;
import com.minibanco.account.service.TransferService;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint de transferencia entre contas.
 */
@Tag(name = "Transfers", description = "Transferencia entre contas")
@RestController
@RequestMapping("/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @Operation(summary = "Transfere um valor entre duas contas",
            description = "Debita a origem e credita o destino na mesma transacao. "
                    + "Se qualquer parte falhar, nada e gravado. Exige Idempotency-Key "
                    + "unica por usuario; repetir a chave com o mesmo corpo devolve o "
                    + "resultado original sem transferir de novo.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Transferencia concluida ou resultado original repetido"),
            @ApiResponse(responseCode = "400",
                    description = "Valor invalido ou Idempotency-Key ausente/invalida"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "403", description = "A conta de origem e de outra pessoa"),
            @ApiResponse(responseCode = "404", description = "Conta de origem ou destino inexistente"),
            @ApiResponse(responseCode = "422", description = "Saldo insuficiente ou contas iguais"),
            @ApiResponse(responseCode = "409",
                    description = "Idempotency-Key reutilizada com outro corpo ou conta modificada simultaneamente")
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse transfer(
            @Parameter(description = "Chave unica por usuario para repetir a requisicao com seguranca",
                    required = true, example = "transferencia-2026-0001")
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateTransferRequest request) {
        return transferService.transfer(request, idempotencyKey);
    }
}
