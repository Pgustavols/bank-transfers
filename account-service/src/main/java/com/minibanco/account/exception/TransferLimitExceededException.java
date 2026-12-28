package com.minibanco.account.exception;

import java.math.BigDecimal;

/**
 * Transferencia recusada por limite por operacao ou limite diario.
 */
public class TransferLimitExceededException extends RuntimeException {

    private final String scope;
    private final BigDecimal limit;
    private final BigDecimal attemptedAmount;

    public TransferLimitExceededException(String scope, BigDecimal limit, BigDecimal attemptedAmount) {
        super("per_transfer".equals(scope)
                ? "Transfer amount exceeds the per-transfer limit of " + limit
                : "Daily transfer limit of " + limit + " would be exceeded");
        this.scope = scope;
        this.limit = limit;
        this.attemptedAmount = attemptedAmount;
    }

    public String getScope() {
        return scope;
    }

    public BigDecimal getLimit() {
        return limit;
    }

    public BigDecimal getAttemptedAmount() {
        return attemptedAmount;
    }
}
