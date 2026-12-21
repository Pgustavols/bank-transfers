package com.minibanco.notification.repository;

import com.minibanco.notification.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Acesso a dados das notificacoes.
 */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Usado pela idempotencia do consumidor: ja notificamos esta transferencia? */
    Optional<Notification> findByTransferId(Long transferId);
}
