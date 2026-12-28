package com.minibanco.account.exception;

import java.math.BigDecimal;

/**
 * Deposito ou saque recusado por limite por operacao ou limite diario.
 *
 * <p>Semelhante a {@link TransferLimitExceededException}, mas carrega tambem
 * a operacao para a API devolver o titulo e as propriedades corretas.
 */
public class OperationLimitExceededException extends RuntimeException {

    private final String operation;
    private final String scope;
    private final BigDecimal limit;
    private final BigDecimal attemptedAmount;

    public OperationLimitExceededException(String operation,
                                           String scope,
                                           BigDecimal limit,
                                           BigDecimal attemptedAmount) {
        super(operationLabel(operation) + " "
                + ("per_operation".equals(scope)
                ? "amount exceeds the per-operation limit of " + limit
                : "daily limit of " + limit + " would be exceeded"));
        this.operation = operation;
        this.scope = scope;
        this.limit = limit;
        this.attemptedAmount = attemptedAmount;
    }

    private static String operationLabel(String operation) {
        return switch (operation) {
            case "DEPOSIT" -> "Deposit";
            case "WITHDRAWAL" -> "Withdrawal";
            default -> operation;
        };
    }

    public String getOperation() {
        return operation;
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

    public String getTitle() {
        return operationLabel(operation) + " limit exceeded";
    }
}
