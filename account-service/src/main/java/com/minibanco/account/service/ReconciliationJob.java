package com.minibanco.account.service;

import com.minibanco.account.api.dto.ReconciliationResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Job periodico de conciliacao: compara o saldo de todas as contas com a soma
 * do ledger e registra divergencias no log. Nao corrige nada automaticamente:
 * divergencia e incidente para investigacao, nao algo para mascarar.
 */
@Component
@ConditionalOnProperty(name = "reconciliation.job.enabled", havingValue = "true", matchIfMissing = true)
public class ReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationJob.class);

    private final ReconciliationService reconciliationService;

    public ReconciliationJob(ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @Scheduled(fixedDelayString = "${reconciliation.job.interval-ms:300000}",
            initialDelayString = "${reconciliation.job.initial-delay-ms:300000}")
    public void reconcileAll() {
        List<ReconciliationResponse> results = reconciliationService.reconcileAll();
        List<ReconciliationResponse> divergences = results.stream()
                .filter(result -> !result.consistent())
                .toList();
        if (divergences.isEmpty()) {
            log.info("Ledger reconciliation checked {} accounts: all consistent", results.size());
            return;
        }
        for (ReconciliationResponse divergence : divergences) {
            log.error("Ledger divergence on account {}: accountBalance={} ledgerBalance={}",
                    divergence.accountId(), divergence.accountBalance(), divergence.ledgerBalance());
        }
    }
}
