package com.minibanco.account.repository;

import com.minibanco.account.domain.Transfer;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Acesso ao historico de transferencias.
 */
public interface TransferRepository extends JpaRepository<Transfer, Long> {
}
