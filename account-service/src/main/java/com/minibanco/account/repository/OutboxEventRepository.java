package com.minibanco.account.repository;

import com.minibanco.account.domain.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    /**
     * Proximos eventos ainda nao publicados, em ordem de insercao.
     *
     * <p>Limite de 50 por rodada para nao segurar um lote gigante enquanto o
     * broker esta lento. Em ordem de id preserva a ordem das transferencias.
     */
    List<OutboxEvent> findTop50ByPublishedAtIsNullOrderByIdAsc();
}
