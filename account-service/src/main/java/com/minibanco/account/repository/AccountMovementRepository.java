package com.minibanco.account.repository;

import com.minibanco.account.domain.AccountMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Acesso a dados do historico de movimentacoes.
 */
public interface AccountMovementRepository extends JpaRepository<AccountMovement, Long> {

    /** Ultimas movimentacoes de uma conta, mais recentes primeiro. */
    List<AccountMovement> findTop10ByAccountIdOrderByCreatedAtDescIdDesc(Long accountId);
}
