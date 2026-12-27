package com.minibanco.account.exception;

/**
 * Tentativa de debitar (saque/transferencia) uma conta congelada.
 */
public class AccountFrozenException extends RuntimeException {

    private final Long accountId;

    public AccountFrozenException(Long accountId) {
        super("Account " + accountId + " is frozen and cannot send money");
        this.accountId = accountId;
    }

    public Long getAccountId() {
        return accountId;
    }
}
