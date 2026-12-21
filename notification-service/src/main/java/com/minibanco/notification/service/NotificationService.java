package com.minibanco.notification.service;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.domain.Notification;
import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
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

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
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
                event.amount(),
                event.occurredAt()));
        return NotificationResponse.from(notification);
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> findAll() {
        // Mais recentes primeiro: a ultima notificacao recebida aparece no topo.
        return notificationRepository.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .map(NotificationResponse::from)
                .toList();
    }
}
