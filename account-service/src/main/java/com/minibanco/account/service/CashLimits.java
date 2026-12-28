package com.minibanco.account.service;

import com.minibanco.account.exception.OperationLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Limites de negocio de deposito e saque.
 *
 * <p>Assim como as transferencias, cada operacao tem limite por valor e limite
 * diario soma do dia civil no fuso configurado (padrao America/Sao_Paulo).
 * Os valores sao configuraveis por ambiente para permitir demonstracoes e
 * testes sem alterar codigo.
 */
@Component
public class CashLimits {

    private final BigDecimal depositMaxAmount;
    private final BigDecimal depositDailyMaxAmount;
    private final BigDecimal withdrawalMaxAmount;
    private final BigDecimal withdrawalDailyMaxAmount;
    private final ZoneId dayZone;

    public CashLimits(
            @Value("${limits.deposit.max-amount:50000.00}") BigDecimal depositMaxAmount,
            @Value("${limits.deposit.daily-max-amount:100000.00}") BigDecimal depositDailyMaxAmount,
            @Value("${limits.withdrawal.max-amount:5000.00}") BigDecimal withdrawalMaxAmount,
            @Value("${limits.withdrawal.daily-max-amount:10000.00}") BigDecimal withdrawalDailyMaxAmount,
            @Value("${limits.transfer.day-zone:America/Sao_Paulo}") String dayZone) {
        this.depositMaxAmount = depositMaxAmount;
        this.depositDailyMaxAmount = depositDailyMaxAmount;
        this.withdrawalMaxAmount = withdrawalMaxAmount;
        this.withdrawalDailyMaxAmount = withdrawalDailyMaxAmount;
        this.dayZone = ZoneId.of(dayZone);
    }

    public void checkDepositPerOperation(BigDecimal amount) {
        checkPerOperation("DEPOSIT", amount, depositMaxAmount);
    }

    public void checkDepositDaily(BigDecimal depositedToday, BigDecimal amount) {
        checkDaily("DEPOSIT", depositedToday, amount, depositDailyMaxAmount);
    }

    public void checkWithdrawalPerOperation(BigDecimal amount) {
        checkPerOperation("WITHDRAWAL", amount, withdrawalMaxAmount);
    }

    public void checkWithdrawalDaily(BigDecimal withdrawnToday, BigDecimal amount) {
        checkDaily("WITHDRAWAL", withdrawnToday, amount, withdrawalDailyMaxAmount);
    }

    /** Inicio do dia civil atual no fuso configurado, como Instant UTC. */
    public Instant dayStart() {
        return LocalDate.now(dayZone).atStartOfDay(dayZone).toInstant();
    }

    /** Inicio do proximo dia civil (limite exclusivo do intervalo). */
    public Instant dayEnd() {
        return LocalDate.now(dayZone).plusDays(1).atStartOfDay(dayZone).toInstant();
    }

    private static void checkPerOperation(String operation, BigDecimal amount, BigDecimal limit) {
        if (amount.compareTo(limit) > 0) {
            throw new OperationLimitExceededException(operation, "per_operation", limit, amount);
        }
    }

    private static void checkDaily(String operation,
                                   BigDecimal currentTotal,
                                   BigDecimal amount,
                                   BigDecimal limit) {
        BigDecimal current = currentTotal == null ? BigDecimal.ZERO : currentTotal;
        BigDecimal attempted = current.add(amount);
        if (attempted.compareTo(limit) > 0) {
            throw new OperationLimitExceededException(operation, "daily", limit, attempted);
        }
    }
}
