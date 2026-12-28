package com.minibanco.notification.service;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.domain.Notification;
import com.minibanco.notification.domain.NotificationRead;
import com.minibanco.notification.domain.NotificationReadId;
import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.exception.NotificationForbiddenException;
import com.minibanco.notification.exception.NotificationNotFoundException;
import com.minibanco.notification.repository.NotificationReadRepository;
import com.minibanco.notification.repository.NotificationRepository;
import com.minibanco.notification.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Regras de negocio das notificacoes.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notificationRepository;
    private final NotificationReadRepository notificationReadRepository;
    private final CurrentUser currentUser;

    public NotificationService(NotificationRepository notificationRepository,
                               NotificationReadRepository notificationReadRepository,
                               CurrentUser currentUser) {
        this.notificationRepository = notificationRepository;
        this.notificationReadRepository = notificationReadRepository;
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
        List<Notification> notifications = notificationRepository
                .findByFromOwnerSubjectOrToOwnerSubjectOrderByIdDesc(subject, subject);
        if (notifications.isEmpty()) {
            return List.of();
        }
        List<Long> notificationIds = notifications.stream().map(Notification::getId).toList();
        Map<Long, Instant> readAtByNotification = notificationReadRepository
                .findReads(subject, notificationIds)
                .stream()
                .collect(Collectors.toMap(NotificationRead::getNotificationId,
                        NotificationRead::getReadAt, (first, second) -> first));
        return notifications.stream()
                .map(notification -> NotificationResponse.from(
                        notification, readAtByNotification.get(notification.getId())))
                .toList();
    }

    /**
     * Marca uma notificacao como lida para o usuario autenticado.
     *
     * <p>O estado de leitura e por usuario: pagador e recebedor da mesma
     * transferencia leem cada um o proprio read_at. Idempotente: repetir o
     * PATCH preserva o horario da primeira leitura.
     */
    @Transactional
    public NotificationResponse markRead(Long id) {
        String subject = currentUser.subject();
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException(id));
        if (!notification.belongsTo(subject)) {
            throw new NotificationForbiddenException(id);
        }
        NotificationReadId readId = new NotificationReadId(id, subject);
        Optional<NotificationRead> existing = notificationReadRepository.findById(readId);
        // DATETIMEOFFSET(6) guarda microssegundos; truncar aqui garante que a
        // resposta do PATCH seja igual ao valor que o GET devolvera depois.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        NotificationRead read = existing.orElseGet(() ->
                notificationReadRepository.save(new NotificationRead(id, subject, now)));
        return NotificationResponse.from(notification, read.getReadAt());
    }
}
