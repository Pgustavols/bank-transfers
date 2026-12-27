package com.minibanco.notification.service;

import com.minibanco.notification.api.dto.NotificationResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Mantem as conexoes SSE abertas por usuario autenticado.
 *
 * <p>Cada subject tem uma lista de emitters (o usuario pode ter mais de uma
 * aba). Quando uma transferencia e consumida, o evento e enviado somente para
 * os subjects donos das contas de origem e destino. Emitters sao removidos
 * quando a conexao termina, expira ou falha.
 */
@Service
public class NotificationStreamService {

    private static final Logger log = LoggerFactory.getLogger(NotificationStreamService.class);
    private static final long EMITTER_TIMEOUT_MS = Duration.ofMinutes(30).toMillis();

    private final Map<String, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(String subject) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        List<SseEmitter> subjectEmitters =
                emitters.computeIfAbsent(subject, key -> new CopyOnWriteArrayList<>());
        subjectEmitters.add(emitter);

        Runnable remove = () -> remove(subject, emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(error -> remove.run());

        try {
            emitter.send(SseEmitter.event().name("connected").data("ok", MediaType.TEXT_PLAIN));
        } catch (IOException ex) {
            remove.run();
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    /** Envia a notificacao para os donos das contas de origem e destino. */
    public void publish(NotificationResponse notification) {
        Set<String> subjects = new LinkedHashSet<>();
        if (notification.fromOwnerSubject() != null) {
            subjects.add(notification.fromOwnerSubject());
        }
        if (notification.toOwnerSubject() != null) {
            subjects.add(notification.toOwnerSubject());
        }
        for (String subject : subjects) {
            List<SseEmitter> subjectEmitters = emitters.get(subject);
            if (subjectEmitters == null) {
                continue;
            }
            for (SseEmitter emitter : subjectEmitters) {
                try {
                    emitter.send(SseEmitter.event()
                            .id(String.valueOf(notification.id()))
                            .name("notification")
                            .data(notification, MediaType.APPLICATION_JSON));
                } catch (IOException | IllegalStateException ex) {
                    log.debug("Removing closed SSE emitter for subject {}: {}", subject, ex.getMessage());
                    remove(subject, emitter);
                    try {
                        emitter.complete();
                    } catch (RuntimeException ignored) {
                        // Conexao ja encerrada.
                    }
                }
            }
        }
    }

    /** Heartbeat para evitar timeout de proxies e detectar conexoes mortas. */
    @Scheduled(fixedDelayString = "${notifications.stream.heartbeat-ms:15000}")
    public void heartbeat() {
        emitters.forEach((subject, subjectEmitters) -> {
            for (SseEmitter emitter : subjectEmitters) {
                try {
                    emitter.send(SseEmitter.event().comment("keepalive"));
                } catch (IOException | IllegalStateException ex) {
                    remove(subject, emitter);
                    emitter.completeWithError(ex);
                }
            }
        });
    }

    int activeEmitters(String subject) {
        List<SseEmitter> subjectEmitters = emitters.get(subject);
        return subjectEmitters == null ? 0 : subjectEmitters.size();
    }

    private void remove(String subject, SseEmitter emitter) {
        List<SseEmitter> subjectEmitters = emitters.get(subject);
        if (subjectEmitters == null) {
            return;
        }
        subjectEmitters.remove(emitter);
        if (subjectEmitters.isEmpty()) {
            emitters.remove(subject, subjectEmitters);
        }
    }
}
