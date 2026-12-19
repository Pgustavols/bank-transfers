package com.minibanco.account.exception;

/**
 * A conta existe, mas o subject autenticado nao e o dono.
 * Mapeada para HTTP 403 pelo handler global.
 */
public class AccountForbiddenException extends RuntimeException {

    private final Long accountId;

    public AccountForbiddenException(Long accountId) {
        super("You do not own account: " + accountId);
        this.accountId = accountId;
    }

    public Long getAccountId() {
        return accountId;
    }
}
