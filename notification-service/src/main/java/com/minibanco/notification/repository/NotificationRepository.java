package com.minibanco.notification.repository;

import com.minibanco.notification.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Acesso a dados das notificacoes.
 */
public interface NotificationRepository extends JpaRepository<Notification, Long> {
}
