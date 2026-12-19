package com.minibanco.account.api;

import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.api.dto.CreateAccountRequest;
import com.minibanco.account.api.dto.DepositRequest;
import com.minibanco.account.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Endpoints de conta.
 *
 * <p>Camada fina: valida a entrada e delega para o service.
 */
@Tag(name = "Accounts", description = "Criacao, consulta e deposito em contas")
@RestController
@RequestMapping("/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @Operation(summary = "Cria uma conta",
            description = "O saldo inicial e sempre 0.00; o nome do titular e obrigatorio.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Conta criada para o sub do token"),
            @ApiResponse(responseCode = "400",
                    description = "holderName ausente, vazio ou com mais de 100 caracteres"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido")
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(@Valid @RequestBody CreateAccountRequest request) {
        return accountService.create(request);
    }

    @Operation(summary = "Deposita um valor na conta",
            description = "Soma o valor ao saldo e devolve a conta atualizada.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Deposito aplicado"),
            @ApiResponse(responseCode = "400",
                    description = "Valor ausente, zero/negativo ou com mais de 2 casas decimais"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
            @ApiResponse(responseCode = "403", description = "Conta de outra pessoa"),
            @ApiResponse(responseCode = "404", description = "Conta inexistente")
    })
    @PostMapping("/{id}/deposits")
    public AccountResponse deposit(@PathVariable Long id, @Valid @RequestBody DepositRequest request) {
        return accountService.deposit(id, request.amount());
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

    @Operation(summary = "Lista as contas do usuario autenticado")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contas cujo owner_subject e o sub do token"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou invalido")
    })
    @GetMapping
    public List<AccountResponse> findAll() {
        return accountService.findAll();
    }
}
