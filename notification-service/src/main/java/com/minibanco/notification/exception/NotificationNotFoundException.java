package com.minibanco.notification.exception;

/**
 * Notificacao inexistente para o id informado.
 */
public class NotificationNotFoundException extends RuntimeException {

    public NotificationNotFoundException(Long id) {
        super("Notification " + id + " not found");
    }
}
