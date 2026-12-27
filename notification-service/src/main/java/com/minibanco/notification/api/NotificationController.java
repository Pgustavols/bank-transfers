package com.minibanco.notification.api;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.security.CurrentUser;
import com.minibanco.notification.service.NotificationService;
import com.minibanco.notification.service.NotificationStreamService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * Endpoints de notificacoes.
 */
@RestController
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationService notificationService;
    private final NotificationStreamService notificationStreamService;
    private final CurrentUser currentUser;

    public NotificationController(NotificationService notificationService,
                                  NotificationStreamService notificationStreamService,
                                  CurrentUser currentUser) {
        this.notificationService = notificationService;
        this.notificationStreamService = notificationStreamService;
        this.currentUser = currentUser;
    }

    /** Lista apenas as notificacoes do usuario autenticado. */
    @GetMapping
    public List<NotificationResponse> findForCurrentUser() {
        return notificationService.findForCurrentUser();
    }

    /** Marca uma notificacao do usuario autenticado como lida. */
    @PatchMapping("/{id}/read")
    public NotificationResponse markRead(@PathVariable Long id) {
        return notificationService.markRead(id);
    }

    /** Stream SSE de novas notificacoes do usuario autenticado. */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return notificationStreamService.subscribe(currentUser.subject());
    }
}
