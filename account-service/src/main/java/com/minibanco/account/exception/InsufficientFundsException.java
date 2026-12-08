package com.minibanco.account.exception;

import java.math.BigDecimal;

/**
 * Saldo insuficiente para debitar o valor pedido. Mapeada para HTTP 422.
 */
public class InsufficientFundsException extends RuntimeException {

    private final Long accountId;
    private final BigDecimal balance;
    private final BigDecimal requestedAmount;

    public InsufficientFundsException(Long accountId, BigDecimal balance, BigDecimal requestedAmount) {
        super("Insufficient funds on account " + accountId
                + ": balance " + balance + ", requested " + requestedAmount);
        this.accountId = accountId;
        this.balance = balance;
        this.requestedAmount = requestedAmount;
    }

    public Long getAccountId() {
        return accountId;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public BigDecimal getRequestedAmount() {
        return requestedAmount;
    }
}
