package com.minibanco.notification.repository;

import com.minibanco.notification.domain.NotificationRead;
import com.minibanco.notification.domain.NotificationReadId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * Acesso aos recibos de leitura das notificacoes.
 */
public interface NotificationReadRepository
        extends JpaRepository<NotificationRead, NotificationReadId> {

    @Query("""
            select r from NotificationRead r
            where r.id.ownerSubject = :ownerSubject
              and r.id.notificationId in :notificationIds
            """)
    List<NotificationRead> findReads(
            @Param("ownerSubject") String ownerSubject,
            @Param("notificationIds") Collection<Long> notificationIds);
}
