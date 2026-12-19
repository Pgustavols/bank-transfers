package com.minibanco.account.repository;

import com.minibanco.account.domain.Account;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Acesso a dados da conta.
 *
 * <p>O Spring Data JPA gera a implementacao em tempo de execucao; nao
 * precisamos escrever SQL para o CRUD basico.
 */
public interface AccountRepository extends JpaRepository<Account, Long> {

    List<Account> findByOwnerSubject(String ownerSubject);
}
