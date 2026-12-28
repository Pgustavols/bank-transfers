package com.minibanco.account.repository;

import com.minibanco.account.domain.AccountMovement;
import com.minibanco.account.domain.MovementType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Acesso a dados do historico de movimentacoes.
 *
 * <p>{@link JpaSpecificationExecutor} permite combinar filtros opcionais
 * (tipo, periodo) com paginacao sem multiplicar metodos no repository.
 */
public interface AccountMovementRepository
        extends JpaRepository<AccountMovement, Long>, JpaSpecificationExecutor<AccountMovement> {

    /** Soma das movimentacoes de um tipo no intervalo [from, to); null se nao houver. */
    @Query("select sum(m.amount) from AccountMovement m "
            + "where m.accountId = :accountId and m.type = :type "
            + "and m.createdAt >= :from and m.createdAt < :to")
    BigDecimal sumAmountByAccountAndTypeBetween(@Param("accountId") Long accountId,
                                                @Param("type") MovementType type,
                                                @Param("from") Instant from,
                                                @Param("to") Instant to);
}
