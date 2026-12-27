package com.minibanco.account.service;

import com.minibanco.account.exception.TransferLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Limites de negocio das transferencias enviadas.
 *
 * <p>Sao configuraveis por ambiente para permitir demonstracoes e testes sem
 * alterar codigo. O limite diario considera o dia civil no fuso configurado
 * (padrao America/Sao_Paulo), nao o dia UTC.
 */
@Component
public class TransferLimits {

    private final BigDecimal maxAmount;
    private final BigDecimal dailyMaxAmount;
    private final ZoneId dayZone;

    public TransferLimits(
            @Value("${limits.transfer.max-amount:5000.00}") BigDecimal maxAmount,
            @Value("${limits.transfer.daily-max-amount:10000.00}") BigDecimal dailyMaxAmount,
            @Value("${limits.transfer.day-zone:America/Sao_Paulo}") String dayZone) {
        this.maxAmount = maxAmount;
        this.dailyMaxAmount = dailyMaxAmount;
        this.dayZone = ZoneId.of(dayZone);
    }

    public void checkPerTransfer(BigDecimal amount) {
        if (amount.compareTo(maxAmount) > 0) {
            throw new TransferLimitExceededException("per_transfer", maxAmount, amount);
        }
    }

    public void checkDaily(BigDecimal outgoingToday, BigDecimal amount) {
        BigDecimal current = outgoingToday == null ? BigDecimal.ZERO : outgoingToday;
        BigDecimal attempted = current.add(amount);
        if (attempted.compareTo(dailyMaxAmount) > 0) {
            throw new TransferLimitExceededException("daily", dailyMaxAmount, attempted);
        }
    }

    /** Inicio do dia civil atual no fuso configurado, como Instant UTC. */
    public Instant dayStart() {
        return LocalDate.now(dayZone).atStartOfDay(dayZone).toInstant();
    }

    /** Inicio do proximo dia civil (limite exclusivo do intervalo). */
    public Instant dayEnd() {
        return LocalDate.now(dayZone).plusDays(1).atStartOfDay(dayZone).toInstant();
    }
}
