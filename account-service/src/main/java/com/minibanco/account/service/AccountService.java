package com.minibanco.account.service;

import com.minibanco.account.api.dto.AccountDirectoryEntry;
import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.api.dto.MovementResponse;
import com.minibanco.account.domain.Account;
import com.minibanco.account.domain.AccountMovement;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.repository.AccountMovementRepository;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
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
    private final AccountMovementRepository accountMovementRepository;
    private final CurrentUser currentUser;
    private final IdempotencyService idempotencyService;

    public AccountService(AccountRepository accountRepository,
                          AccountMovementRepository accountMovementRepository,
                          CurrentUser currentUser,
                          IdempotencyService idempotencyService) {
        this.accountRepository = accountRepository;
        this.accountMovementRepository = accountMovementRepository;
        this.currentUser = currentUser;
        this.idempotencyService = idempotencyService;
    }

    /**
     * Abre a conta do usuario autenticado, se ele ainda nao tiver uma.
     *
     * <p>E idempotente: chamar de novo devolve a mesma conta. O titular vem
     * do token (nunca do body). O isolamento SERIALIZABLE mais o lock
     * pessimista na leitura (UPDLOCK no SQL Server) fazem dois primeiros
     * acessos simultaneos serializarem: o segundo espera o commit do primeiro
     * e encontra a conta, em vez de criar outra ou dar deadlock.
     */
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public AccountResponse openForCurrentUser() {
        String subject = currentUser.subject();
        return accountRepository.findFirstByOwnerSubjectOrderByIdAsc(subject)
                .map(AccountResponse::from)
                .orElseGet(() -> AccountResponse.from(
                        accountRepository.save(new Account(currentUser.displayName(), subject))));
    }

    public AccountResponse deposit(Long id, BigDecimal amount, String idempotencyKey) {
        // O fingerprint identifica endpoint + corpo; mudar qualquer um deles
        // com a mesma chave e conflito, nao repeticao.
        String fingerprint = "POST /accounts/" + id + "/deposits|amount="
                + canonicalAmount(amount);
        return idempotencyService.execute(idempotencyKey, fingerprint, AccountResponse.class, () -> {
            Account account = findOwnedAccount(id);
            // Entidade gerenciada: o Hibernate detecta a mudanca de saldo no commit.
            account.credit(amount);
            accountMovementRepository.save(AccountMovement.deposit(account.getId(), amount));
            return AccountResponse.from(account);
        });
    }

    public AccountResponse withdraw(Long id, BigDecimal amount, String idempotencyKey) {
        String fingerprint = "POST /accounts/" + id + "/withdrawals|amount="
                + canonicalAmount(amount);
        return idempotencyService.execute(idempotencyKey, fingerprint, AccountResponse.class, () -> {
            Account account = findOwnedAccount(id);
            // debit() recusa saldo insuficiente com 422 antes de gravar.
            account.debit(amount);
            accountMovementRepository.save(AccountMovement.withdrawal(account.getId(), amount));
            return AccountResponse.from(account);
        });
    }

    /**
     * Diretorio de contas de outros usuarios para o seletor de destino da
     * transferencia. Expoe apenas id e titular: saldo e dono ficam de fora.
     */
    @Transactional(readOnly = true)
    public List<AccountDirectoryEntry> directory() {
        return accountRepository.findByOwnerSubjectNotOrderByHolderNameAsc(currentUser.subject())
                .stream()
                .map(account -> new AccountDirectoryEntry(account.getId(), account.getHolderName()))
                .toList();
    }

    /**
     * Movimentacoes recentes da conta do usuario autenticado, mais novas
     * primeiro. A conta de outra pessoa continua respondendo 403.
     */
    @Transactional(readOnly = true)
    public List<MovementResponse> movements(Long id) {
        Account account = findOwnedAccount(id);
        return accountMovementRepository.findTop10ByAccountIdOrderByCreatedAtDescIdDesc(account.getId())
                .stream()
                .map(MovementResponse::from)
                .toList();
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

    /** Normaliza 10.0 e 10.00 para o mesmo texto no fingerprint. */
    static String canonicalAmount(BigDecimal amount) {
        return amount == null ? "null" : amount.stripTrailingZeros().toPlainString();
    }
}
