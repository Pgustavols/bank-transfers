package com.minibanco.notification.service;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.domain.Notification;
import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.repository.NotificationRepository;
import com.minibanco.notification.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Regras de negocio das notificacoes.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notificationRepository;
    private final CurrentUser currentUser;

    public NotificationService(NotificationRepository notificationRepository, CurrentUser currentUser) {
        this.notificationRepository = notificationRepository;
        this.currentUser = currentUser;
    }

    /**
     * Registra a notificacao de uma transferencia concluida, no maximo uma vez.
     *
     * <p>O outbox do account-service entrega at-least-once e o retry pode
     * reentregar o mesmo evento. Se a transferencia ja foi notificada, devolve
     * a notificacao existente em vez de criar outra. A constraint unica em
     * {@code transfer_id} cobre duas instancias consumindo ao mesmo tempo: a
     * perdedora falha, o retry tenta de novo e cai neste mesmo caminho.
     */
    @Transactional
    public NotificationResponse record(TransferCompletedEvent event) {
        validateEvent(event);
        Optional<Notification> existing = notificationRepository.findByTransferId(event.transferId());
        if (existing.isPresent()) {
            log.info("Notification {} already exists for transfer {}; skipping duplicate event",
                    existing.get().getId(), event.transferId());
            return NotificationResponse.from(existing.get());
        }
        Notification notification = notificationRepository.save(new Notification(
                event.transferId(),
                event.fromAccountId(),
                event.toAccountId(),
                event.fromOwnerSubject(),
                event.toOwnerSubject(),
                event.amount(),
                event.occurredAt()));
        return NotificationResponse.from(notification);
    }

    private static void validateEvent(TransferCompletedEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("transfer-completed event is required");
        }
        if (event.transferId() == null || event.fromAccountId() == null || event.toAccountId() == null) {
            throw new IllegalArgumentException("transferId, fromAccountId and toAccountId are required");
        }
        if (event.amount() == null || event.amount().signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        if (event.occurredAt() == null) {
            throw new IllegalArgumentException("occurredAt is required");
        }
    }

    /**
     * Notificacoes do usuario autenticado: ele precisa ser dono da conta de
     * origem ou de destino. Notificacoes de terceiros nunca saem da consulta.
     */
    @Transactional(readOnly = true)
    public List<NotificationResponse> findForCurrentUser() {
        String subject = currentUser.subject();
        return notificationRepository
                .findByFromOwnerSubjectOrToOwnerSubjectOrderByIdDesc(subject, subject)
                .stream()
                .map(NotificationResponse::from)
                .toList();
    }
}
