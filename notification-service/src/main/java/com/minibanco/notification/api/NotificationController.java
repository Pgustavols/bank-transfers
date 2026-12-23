package com.minibanco.notification.api;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.service.NotificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Endpoints de notificacoes.
 */
@RestController
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /** Lista apenas as notificacoes do usuario autenticado. */
    @GetMapping
    public List<NotificationResponse> findForCurrentUser() {
        return notificationService.findForCurrentUser();
    }
}
