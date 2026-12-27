package com.minibanco.account.api.dto;

import com.minibanco.account.domain.AccountMovement;
import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Pagina de movimentacoes exposta por {@code GET /accounts/{id}/movements}.
 */
public record MovementPageResponse(
        List<MovementResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext) {

    public static MovementPageResponse from(Page<AccountMovement> result) {
        return new MovementPageResponse(
                result.getContent().stream().map(MovementResponse::from).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.hasNext());
    }
}
