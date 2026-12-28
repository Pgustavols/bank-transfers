package com.minibanco.account.service;

import com.minibanco.account.api.dto.AccountLookupResponse;
import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.api.dto.MovementPageResponse;
import com.minibanco.account.cache.AccountCache;
import com.minibanco.account.domain.Account;
import com.minibanco.account.domain.AccountMovement;
import com.minibanco.account.domain.MovementType;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.exception.InvalidMovementQueryException;
import com.minibanco.account.exception.InvalidTransferException;
import com.minibanco.account.exception.InvalidTransferKeyException;
import com.minibanco.account.exception.RecipientNotFoundException;
import com.minibanco.account.repository.AccountMovementRepository;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.security.CurrentUser;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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
    private final AccountCache accountCache;
    private final LedgerService ledgerService;
    private final CashLimits cashLimits;

    public AccountService(AccountRepository accountRepository,
                          AccountMovementRepository accountMovementRepository,
                          CurrentUser currentUser,
                          IdempotencyService idempotencyService,
                          AccountCache accountCache,
                          LedgerService ledgerService,
                          CashLimits cashLimits) {
        this.accountRepository = accountRepository;
        this.accountMovementRepository = accountMovementRepository;
        this.currentUser = currentUser;
        this.idempotencyService = idempotencyService;
        this.accountCache = accountCache;
        this.ledgerService = ledgerService;
        this.cashLimits = cashLimits;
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
        Optional<AccountResponse> cached = accountCache.findByOwner(subject);
        if (cached.isPresent()) {
            return cached.get();
        }
        long stamp = accountCache.readStamp();
        String transferKey = currentUser.transferKey().orElse(null);
        AccountResponse response = accountRepository.findFirstByOwnerSubjectOrderByIdAsc(subject)
                .map(existing -> {
                    // Backfill para contas criadas antes da chave existir.
                    existing.assignTransferKeyIfAbsent(transferKey);
                    return AccountResponse.from(existing);
                })
                .orElseGet(() -> AccountResponse.from(
                        accountRepository.save(new Account(currentUser.displayName(), subject, transferKey))));
        // So guarda depois do commit: se a transacao falhar, nao fica conta fantasma no cache.
        cacheAfterCommit(response, stamp);
        return response;
    }

    public AccountResponse deposit(Long id, BigDecimal amount, String idempotencyKey) {
        // O fingerprint identifica endpoint + corpo; mudar qualquer um deles
        // com a mesma chave e conflito, nao repeticao.
        String fingerprint = "POST /accounts/" + id + "/deposits|amount="
                + canonicalAmount(amount);
        AccountResponse response = idempotencyService.execute(idempotencyKey, fingerprint,
                AccountResponse.class, () -> {
                    Account account = findOwnedAccount(id);
                    cashLimits.checkDepositPerOperation(amount);
                    BigDecimal depositedToday = accountMovementRepository
                            .sumAmountByAccountAndTypeBetween(account.getId(), MovementType.DEPOSIT,
                                    cashLimits.dayStart(), cashLimits.dayEnd());
                    cashLimits.checkDepositDaily(depositedToday, amount);
                    // Entidade gerenciada: o Hibernate detecta a mudanca de saldo no commit.
                    account.credit(amount);
                    accountMovementRepository.save(AccountMovement.deposit(account.getId(), amount));
                    ledgerService.recordDeposit(account.getId(), amount, Instant.now());
                    return AccountResponse.from(account);
                });
        // execute() so retorna depois do commit; invalida para a proxima leitura vir do banco.
        // Atualizar o cache aqui poderia sobrescrever uma escrita concorrente mais nova.
        accountCache.evict(id);
        return response;
    }

    public AccountResponse withdraw(Long id, BigDecimal amount, String idempotencyKey) {
        String fingerprint = "POST /accounts/" + id + "/withdrawals|amount="
                + canonicalAmount(amount);
        AccountResponse response = idempotencyService.execute(idempotencyKey, fingerprint,
                AccountResponse.class, () -> {
                    Account account = findOwnedAccount(id);
                    // Conta congelada tem precedencia sobre limite/saldo.
                    account.assertNotFrozen();
                    cashLimits.checkWithdrawalPerOperation(amount);
                    BigDecimal withdrawnToday = accountMovementRepository
                            .sumAmountByAccountAndTypeBetween(account.getId(), MovementType.WITHDRAWAL,
                                    cashLimits.dayStart(), cashLimits.dayEnd());
                    cashLimits.checkWithdrawalDaily(withdrawnToday, amount);
                    // debit() recusa saldo insuficiente com 422 antes de gravar.
                    account.debit(amount);
                    accountMovementRepository.save(AccountMovement.withdrawal(account.getId(), amount));
                    ledgerService.recordWithdrawal(account.getId(), amount, Instant.now());
                    return AccountResponse.from(account);
                });
        accountCache.evict(id);
        return response;
    }

    /**
     * Busca pontual de destinatario por e-mail ou username. Nao existe listagem
     * publica de contas: o cliente precisa conhecer a chave, e a resposta traz
     * apenas id e titular. A propria conta responde 422.
     */
    @Transactional(readOnly = true)
    public AccountLookupResponse lookupByKey(String rawKey) {
        String normalizedKey = Account.normalizeTransferKey(rawKey);
        if (normalizedKey == null) {
            throw new InvalidTransferKeyException("Transfer key is required");
        }
        Account target = accountRepository.findByTransferKey(normalizedKey)
                .orElseThrow(RecipientNotFoundException::new);
        if (target.isOwnedBy(currentUser.subject())) {
            throw new InvalidTransferException("cannot transfer to your own account");
        }
        return new AccountLookupResponse(target.getId(), target.getHolderName());
    }

    /**
     * Extrato paginado da conta do usuario autenticado, mais recente primeiro.
     *
     * <p>Filtros opcionais: tipo de movimentacao e intervalo [from, to].
     * Paginacao e validada aqui para devolver 400 com ProblemDetail limpo,
     * em vez de deixar o Spring Data estourar erro generico.
     */
    @Transactional(readOnly = true)
    public MovementPageResponse movements(Long id,
                                          MovementType type,
                                          Instant from,
                                          Instant to,
                                          int page,
                                          int size) {
        if (page < 0) {
            throw new InvalidMovementQueryException("page must be >= 0");
        }
        if (size < 1 || size > 100) {
            throw new InvalidMovementQueryException("size must be between 1 and 100");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidMovementQueryException("from must be before or equal to to");
        }
        Account account = findOwnedAccount(id);
        Specification<AccountMovement> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("accountId"), account.getId()));
            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        PageRequest pageable = PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        return MovementPageResponse.from(accountMovementRepository.findAll(specification, pageable));
    }

    /** Congela a conta do usuario autenticado: saques e transferencias enviadas passam a ser recusados. */
    @Transactional
    public AccountResponse freeze(Long id) {
        Account account = findOwnedAccount(id);
        account.freeze();
        evictAfterCommit(id);
        return AccountResponse.from(account);
    }

    /** Reativa a conta do usuario autenticado, liberando novamente as saidas. */
    @Transactional
    public AccountResponse activate(Long id) {
        Account account = findOwnedAccount(id);
        account.activate();
        evictAfterCommit(id);
        return AccountResponse.from(account);
    }

    private void evictAfterCommit(Long id) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    accountCache.evict(id);
                }
            });
        } else {
            accountCache.evict(id);
        }
    }

    @Transactional(readOnly = true)
    public AccountResponse findById(Long id) {
        Optional<AccountResponse> cached = accountCache.findById(id);
        if (cached.isPresent()) {
            AccountResponse response = cached.get();
            // O cache guarda a resposta completa: a autorizacao continua sendo
            // verificada pelo ownerSubject antes de devolver qualquer dado.
            if (!response.ownerSubject().equals(currentUser.subject())) {
                throw new AccountForbiddenException(id);
            }
            return response;
        }
        long stamp = accountCache.readStamp();
        AccountResponse response = AccountResponse.from(findOwnedAccount(id));
        accountCache.putIfFresh(response, stamp);
        return response;
    }

    private void cacheAfterCommit(AccountResponse response, long stamp) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    accountCache.putIfFresh(response, stamp);
                }
            });
        } else {
            accountCache.putIfFresh(response, stamp);
        }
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
