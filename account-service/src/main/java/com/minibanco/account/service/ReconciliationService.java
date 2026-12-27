package com.minibanco.account.service;

import com.minibanco.account.api.dto.ReconciliationResponse;
import com.minibanco.account.domain.Account;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.repository.LedgerEntryRepository;
import com.minibanco.account.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

/**
 * Compara o saldo materializado de cada conta com a soma dos lancamentos do
 * ledger. O saldo em {@code account} continua sendo a leitura rapida; o ledger
 * e a fonte auditavel usada para detectar divergencias.
 */
@Service
public class ReconciliationService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final CurrentUser currentUser;

    public ReconciliationService(AccountRepository accountRepository,
                                 LedgerEntryRepository ledgerEntryRepository,
                                 CurrentUser currentUser) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.currentUser = currentUser;
    }

    /** Conciliacao de uma conta do usuario autenticado. */
    @Transactional(readOnly = true)
    public ReconciliationResponse reconcileAccount(Long accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));
        if (!account.isOwnedBy(currentUser.subject())) {
            throw new AccountForbiddenException(accountId);
        }
        return reconcile(account);
    }

    /** Conciliacao de todas as contas; usada pelo job periodico. */
    @Transactional(readOnly = true)
    public List<ReconciliationResponse> reconcileAll() {
        return accountRepository.findAll().stream()
                .map(this::reconcile)
                .toList();
    }

    private ReconciliationResponse reconcile(Account account) {
        BigDecimal accountBalance = account.getBalance().setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal ledgerBalance = ledgerEntryRepository.sumAmountByAccountId(account.getId());
        ledgerBalance = ledgerBalance == null
                ? BigDecimal.ZERO.setScale(2)
                : ledgerBalance.setScale(2, RoundingMode.UNNECESSARY);
        long entryCount = ledgerEntryRepository.countByAccountId(account.getId());
        boolean consistent = accountBalance.compareTo(ledgerBalance) == 0;
        return new ReconciliationResponse(
                account.getId(),
                accountBalance,
                ledgerBalance,
                consistent,
                entryCount,
                Instant.now());
    }
}
