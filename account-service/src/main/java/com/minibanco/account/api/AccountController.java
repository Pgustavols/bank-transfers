package com.minibanco.account.api;

import com.minibanco.account.api.dto.AccountLookupResponse;
import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.api.dto.DepositRequest;
import com.minibanco.account.api.dto.MovementPageResponse;
import com.minibanco.account.api.dto.ReconciliationResponse;
import com.minibanco.account.api.dto.WithdrawRequest;
import com.minibanco.account.domain.MovementType;
import com.minibanco.account.service.AccountService;
import com.minibanco.account.service.ReconciliationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Endpoints de conta.
 *
 * <p>Camada fina: valida a entrada e delega para o service.
 */
@Tag(name = "Accounts", description = "Conta unica do usuario, deposito, saque e busca de destinatario")
@RestController
@RequestMapping("/accounts")
public class AccountController {

    private final AccountService accountService;
    private final ReconciliationService reconciliationService;

    public AccountController(AccountService accountService,
                             ReconciliationService reconciliationService) {
        this.accountService = accountService;
        this.reconciliationService = reconciliationService;
    }

    @Operation(summary = "Abre (ou devolve) a conta do usuario autenticado",
            description = "Idempotente. Na primeira chamada cria uma conta com saldo "
                    + "0.00 e titular vindo do token (claim name); nas seguintes devolve "
                    + "a mesma conta. Cada usuario tem no maximo uma conta.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Conta criada agora ou ja existente"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido")
    })
    @PostMapping("/me")
    public AccountResponse openMyAccount() {
        return accountService.openForCurrentUser();
    }

    @Operation(summary = "Deposita um valor na conta",
            description = "Soma o valor ao saldo e devolve a conta atualizada. "
                    + "Exige Idempotency-Key unica por usuario; repetir a chave "
                    + "com o mesmo corpo devolve o resultado original.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Deposito aplicado ou resultado original repetido"),
            @ApiResponse(responseCode = "400",
                    description = "Valor invalido ou Idempotency-Key ausente/invalida"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "403", description = "Conta de outra pessoa"),
            @ApiResponse(responseCode = "404", description = "Conta inexistente"),
            @ApiResponse(responseCode = "409",
                    description = "Idempotency-Key reutilizada com outro corpo ou conta modificada simultaneamente")
    })
    @PostMapping("/{id}/deposits")
    public AccountResponse deposit(
            @PathVariable Long id,
            @Parameter(description = "Chave unica por usuario para repetir a requisicao com seguranca",
                    required = true, example = "deposito-2026-0001")
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody DepositRequest request) {
        return accountService.deposit(id, request.amount(), idempotencyKey);
    }

    @Operation(summary = "Saca um valor da conta",
            description = "Subtrai o valor do saldo e devolve a conta atualizada. "
                    + "Saldo insuficiente retorna 422. Exige Idempotency-Key unica "
                    + "por usuario, como o deposito.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Saque aplicado ou resultado original repetido"),
            @ApiResponse(responseCode = "400",
                    description = "Valor invalido ou Idempotency-Key ausente/invalida"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "403", description = "Conta de outra pessoa"),
            @ApiResponse(responseCode = "404", description = "Conta inexistente"),
            @ApiResponse(responseCode = "409",
                    description = "Idempotency-Key reutilizada com outro corpo ou conta modificada simultaneamente"),
            @ApiResponse(responseCode = "422", description = "Saldo insuficiente")
    })
    @PostMapping("/{id}/withdrawals")
    public AccountResponse withdraw(
            @PathVariable Long id,
            @Parameter(description = "Chave unica por usuario para repetir a requisicao com seguranca",
                    required = true, example = "saque-2026-0001")
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody WithdrawRequest request) {
        return accountService.withdraw(id, request.amount(), idempotencyKey);
    }

    @Operation(summary = "Congela a conta do usuario autenticado",
            description = "Conta FROZEN continua recebendo depositos e transferencias, "
                    + "mas recusa saques e transferencias enviadas com 422. Idempotente.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Conta congelada"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "403", description = "Conta de outra pessoa"),
            @ApiResponse(responseCode = "404", description = "Conta inexistente")
    })
    @PostMapping("/{id}/freeze")
    public AccountResponse freeze(@PathVariable Long id) {
        return accountService.freeze(id);
    }

    @Operation(summary = "Reativa a conta do usuario autenticado",
            description = "Volta o status para ACTIVE, liberando saques e "
                    + "transferencias enviadas. Idempotente.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Conta reativada"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "403", description = "Conta de outra pessoa"),
            @ApiResponse(responseCode = "404", description = "Conta inexistente")
    })
    @PostMapping("/{id}/activate")
    public AccountResponse activate(@PathVariable Long id) {
        return accountService.activate(id);
    }

    @Operation(summary = "Busca um destinatario por chave (e-mail ou username)",
            description = "Busca pontual: devolve apenas id e nome do titular de "
                    + "uma conta de outro usuario. Nao existe listagem publica de contas.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Destinatario encontrado"),
            @ApiResponse(responseCode = "400", description = "Chave vazia"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "404", description = "Nenhuma conta encontrada para a chave"),
            @ApiResponse(responseCode = "422", description = "Nao e possivel transferir para a propria conta")
    })
    @GetMapping("/lookup")
    public AccountLookupResponse lookup(@RequestParam("key") String key) {
        return accountService.lookupByKey(key);
    }

    @Operation(summary = "Extrato paginado da conta",
            description = "Depositos, saques e transferencias da conta, mais recentes "
                    + "primeiro. Filtros opcionais por tipo e periodo (from/to em ISO-8601). "
                    + "Apenas o dono da conta pode consultar.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Pagina de movimentacoes"),
            @ApiResponse(responseCode = "400", description = "Filtro, pagina ou tamanho invalido"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "403", description = "Conta de outra pessoa"),
            @ApiResponse(responseCode = "404", description = "Conta inexistente")
    })
    @GetMapping("/{id}/movements")
    public MovementPageResponse movements(
            @PathVariable Long id,
            @RequestParam(required = false) MovementType type,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return accountService.movements(id, type, from, to, page, size);
    }

    @Operation(summary = "Concilia o saldo da conta contra o ledger",
            description = "Compara o saldo materializado em account com a soma dos "
                    + "lancamentos imutaveis de partidas dobradas do ledger. Apenas o "
                    + "dono da conta pode consultar.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Resultado da conciliacao"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "403", description = "Conta de outra pessoa"),
            @ApiResponse(responseCode = "404", description = "Conta inexistente")
    })
    @GetMapping("/{id}/reconciliation")
    public ReconciliationResponse reconciliation(@PathVariable Long id) {
        return reconciliationService.reconcileAccount(id);
    }

    @Operation(summary = "Busca uma conta pelo id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Conta encontrada"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "403", description = "Conta de outra pessoa"),
            @ApiResponse(responseCode = "404", description = "Conta inexistente")
    })
    @GetMapping("/{id}")
    public AccountResponse findById(@PathVariable Long id) {
        return accountService.findById(id);
    }

    @Operation(summary = "Lista as contas do usuario autenticado",
            description = "Mantido para consulta; a UI usa POST /accounts/me, que "
                    + "devolve a conta unica do usuario.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contas cujo owner_subject e o sub do token"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido")
    })
    @GetMapping
    public List<AccountResponse> findAll() {
        return accountService.findAll();
    }
}
