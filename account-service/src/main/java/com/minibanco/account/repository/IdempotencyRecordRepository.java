package com.minibanco.account.repository;

import com.minibanco.account.domain.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Acesso aos registros de idempotencia.
 *
 * <p>A busca e sempre pelo par dono + chave, porque a unicidade e por usuario.
 */
public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {

    Optional<IdempotencyRecord> findByOwnerSubjectAndIdempotencyKey(
            String ownerSubject, String idempotencyKey);
}
