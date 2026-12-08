package com.minibanco.account.api.dto;

import com.minibanco.account.domain.Account;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Resposta de conta exposta pela API.
 *
 * <p>A entidade JPA nunca sai do service: ela e convertida para este record.
 */
public record AccountResponse(Long id, String holderName, BigDecimal balance, Instant createdAt) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getHolderName(),
                account.getBalance(),
                account.getCreatedAt());
    }
}
