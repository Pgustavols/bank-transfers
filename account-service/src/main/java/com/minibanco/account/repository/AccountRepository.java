package com.minibanco.account.repository;

import com.minibanco.account.domain.Account;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Acesso a dados da conta.
 *
 * <p>O Spring Data JPA gera a implementacao em tempo de execucao; nao
 * precisamos escrever SQL para o CRUD basico.
 */
public interface AccountRepository extends JpaRepository<Account, Long> {
}
