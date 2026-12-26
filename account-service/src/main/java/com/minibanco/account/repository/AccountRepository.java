package com.minibanco.account.repository;

import com.minibanco.account.domain.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Acesso a dados da conta.
 *
 * <p>O Spring Data JPA gera a implementacao em tempo de execucao; nao
 * precisamos escrever SQL para o CRUD basico.
 */
public interface AccountRepository extends JpaRepository<Account, Long> {

    List<Account> findByOwnerSubject(String ownerSubject);

    /**
     * Conta principal do usuario. Dados antigos podem ter mais de uma conta
     * para o mesmo subject; a API nova sempre usa a mais antiga.
     *
     * <p>O lock pessimista e so para o provisionamento: o Hibernate traduz
     * {@code PESSIMISTIC_WRITE} para {@code WITH (UPDLOCK)} no SQL Server.
     * Combinado com o isolamento SERIALIZABLE do service, dois primeiros
     * acessos simultaneos serializam na leitura (o segundo espera o commit do
     * primeiro) em vez de darem deadlock na hora de inserir. As operacoes de
     * saldo continuam usando o lock otimista ({@code @Version}).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Account> findFirstByOwnerSubjectOrderByIdAsc(String ownerSubject);

    /**
     * Contas de outros usuarios ativos para o seletor de destino.
     * Exclui contas legadas {@code unassigned} da migration V4 para evitar
     * transferencias para contas sem titular valido.
     */
    @Query("""
            SELECT a FROM Account a
            WHERE a.ownerSubject <> :ownerSubject
              AND a.ownerSubject <> 'unassigned'
            ORDER BY a.holderName ASC
            """)
    List<Account> findDirectoryAccounts(@Param("ownerSubject") String ownerSubject);
}
