package com.minibanco.account.service;

import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.api.dto.CreateAccountRequest;
import com.minibanco.account.domain.Account;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.repository.AccountRepository;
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

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional
    public AccountResponse create(CreateAccountRequest request) {
        Account account = accountRepository.save(new Account(request.holderName()));
        return AccountResponse.from(account);
    }

    @Transactional
    public AccountResponse deposit(Long id, BigDecimal amount) {
        Account account = findAccount(id);
        // Entidade gerenciada: o Hibernate detecta a mudanca de saldo no commit.
        account.credit(amount);
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public AccountResponse findById(Long id) {
        return AccountResponse.from(findAccount(id));
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> findAll() {
        return accountRepository.findAll().stream()
                .map(AccountResponse::from)
                .toList();
    }

    private Account findAccount(Long id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new AccountNotFoundException(id));
    }
}
