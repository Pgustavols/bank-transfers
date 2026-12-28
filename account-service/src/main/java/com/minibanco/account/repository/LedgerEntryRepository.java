package com.minibanco.account.repository;

import com.minibanco.account.domain.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;

/**
 * Acesso ao ledger. A aplicacao so insere linhas; nao ha update/delete das
 * entidades (a entidade e {@code @Immutable}).
 */
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    /** Soma assinada dos lancamentos da conta; {@code null} se a conta ainda nao tem linhas. */
    @Query("select sum(l.amount) from LedgerEntry l where l.accountId = :accountId")
    BigDecimal sumAmountByAccountId(@Param("accountId") Long accountId);

    long countByAccountId(Long accountId);
}
