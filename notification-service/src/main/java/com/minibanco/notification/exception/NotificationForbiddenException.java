package com.minibanco.notification.exception;

/**
 * A notificacao existe, mas pertence a outra pessoa. Nao expoe o conteudo.
 */
public class NotificationForbiddenException extends RuntimeException {

    public NotificationForbiddenException(Long id) {
        super("Notification " + id + " does not belong to the current user");
    }
}
