package com.minibanco.account.repository;

import com.minibanco.account.domain.Transfer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Acesso ao historico de transferencias.
 */
public interface TransferRepository extends JpaRepository<Transfer, Long> {

    /**
     * Soma das transferencias enviadas pela conta no intervalo [from, to).
     * Usada para aplicar o limite diario. Pode devolver {@code null} quando
     * nao houve nenhuma saida no periodo.
     */
    @Query("""
            select sum(t.amount)
            from Transfer t
            where t.fromAccountId = :accountId
              and t.createdAt >= :from
              and t.createdAt < :to
            """)
    BigDecimal sumOutgoingBetween(@Param("accountId") Long accountId,
                                  @Param("from") Instant from,
                                  @Param("to") Instant to);
}
