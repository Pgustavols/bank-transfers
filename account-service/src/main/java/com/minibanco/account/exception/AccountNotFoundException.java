package com.minibanco.account.exception;

/**
 * Conta inexistente. Mapeada para HTTP 404 pelo handler global.
 */
public class AccountNotFoundException extends RuntimeException {

    private final Long accountId;

    public AccountNotFoundException(Long accountId) {
        super("Account not found: " + accountId);
        this.accountId = accountId;
    }

    public Long getAccountId() {
        return accountId;
    }
}
