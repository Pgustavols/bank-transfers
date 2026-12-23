package com.minibanco.notification.repository;

import com.minibanco.notification.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Acesso a dados das notificacoes.
 */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Usado pela idempotencia do consumidor: ja notificamos esta transferencia? */
    Optional<Notification> findByTransferId(Long transferId);

    /**
     * Notificacoes em que o usuario foi origem ou destino, mais recentes
     * primeiro. O subject vem do JWT; ids de conta de outro usuario nunca
     * entram nessa consulta.
     */
    List<Notification> findByFromOwnerSubjectOrToOwnerSubjectOrderByIdDesc(
            String fromOwnerSubject, String toOwnerSubject);
}
