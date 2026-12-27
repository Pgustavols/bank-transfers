package com.minibanco.account.repository;

import com.minibanco.account.domain.AccountMovement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Acesso a dados do historico de movimentacoes.
 *
 * <p>{@link JpaSpecificationExecutor} permite combinar filtros opcionais
 * (tipo, periodo) com paginacao sem multiplicar metodos no repository.
 */
public interface AccountMovementRepository
        extends JpaRepository<AccountMovement, Long>, JpaSpecificationExecutor<AccountMovement> {
}
