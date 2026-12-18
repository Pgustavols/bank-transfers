package com.minibanco.notification.service;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.domain.Notification;
import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.repository.NotificationRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Regras de negocio das notificacoes.
 */
@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public NotificationResponse record(TransferCompletedEvent event) {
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
