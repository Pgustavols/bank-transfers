package com.minibanco.account.logging;

import org.slf4j.MDC;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Cupom de rastreio da requisicao: vai do Angular ate o notification-service.
 *
 * <p>Viaja no header HTTP {@code X-Correlation-Id}, no MDC dos logs e na
 * coluna {@code outbox_event.correlation_id}; o publicador o repassa como
 * header Kafka e o consumidor o coloca de volta no MDC.
 */
public final class CorrelationId {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private CorrelationId() {
    }

    /** Aceita apenas ids seguros (evita quebra de linha/forja em log); senao gera um novo. */
    public static String normalizeOrGenerate(String candidate) {
        if (candidate != null && SAFE.matcher(candidate).matches()) {
            return candidate;
        }
        return UUID.randomUUID().toString();
    }

    public static String current() {
        return MDC.get(MDC_KEY);
    }

    /** Id atual do MDC ou um novo, para operacoes fora de uma requisicao HTTP. */
    public static String currentOrGenerate() {
        String current = current();
        return current != null && !current.isBlank() ? current : UUID.randomUUID().toString();
    }

    public static void set(String correlationId) {
        MDC.put(MDC_KEY, correlationId);
    }

    public static void clear() {
        MDC.remove(MDC_KEY);
    }
}
