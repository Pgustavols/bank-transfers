package com.minibanco.account.service;

import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.api.dto.CreateAccountRequest;
import com.minibanco.account.domain.Account;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Regras de negocio de conta.
 *
 * <p>Toda operacao de escrita roda dentro de uma transacao. O controller nao
 * acessa o repository diretamente.
 */
@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final CurrentUser currentUser;

    public AccountService(AccountRepository accountRepository, CurrentUser currentUser) {
        this.accountRepository = accountRepository;
        this.currentUser = currentUser;
    }

    @Transactional
    public AccountResponse create(CreateAccountRequest request) {
        // O dono e o sub do token, nao um campo do body: o cliente nao escolhe.
        Account account = accountRepository.save(
                new Account(request.holderName(), currentUser.subject()));
        return AccountResponse.from(account);
    }

    @Transactional
    public AccountResponse deposit(Long id, BigDecimal amount) {
        Account account = findOwnedAccount(id);
        // Entidade gerenciada: o Hibernate detecta a mudanca de saldo no commit.
        account.credit(amount);
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public AccountResponse findById(Long id) {
        return AccountResponse.from(findOwnedAccount(id));
    }

    /**
     * So as contas do subject autenticado. Listar as dos outros vazaria saldo.
     */
    @Transactional(readOnly = true)
    public List<AccountResponse> findAll() {
        return accountRepository.findByOwnerSubject(currentUser.subject()).stream()
                .map(AccountResponse::from)
                .toList();
    }

    private Account findOwnedAccount(Long id) {
        Account account = accountRepository.findById(id)
                .orElseThrow(() -> new AccountNotFoundException(id));
        if (!account.isOwnedBy(currentUser.subject())) {
            throw new AccountForbiddenException(id);
        }
        return account;
    }
}
