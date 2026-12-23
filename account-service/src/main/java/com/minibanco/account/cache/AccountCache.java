package com.minibanco.account.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.minibanco.account.api.dto.AccountResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Cache local (Caffeine) das contas por id e por dono.
 *
 * <p>Guarda o {@link AccountResponse} (incluindo o saldo) para evitar ir ao
 * banco em leituras repetidas de {@code POST /accounts/me} e
 * {@code GET /accounts/{id}}. O cache e local a cada instancia da JVM: em
 * varias replicas cada uma teria a sua copia (ver ADR 0014).
 *
 * <p>O TTL curto e a invalidacao explicita nas escritas limitam o tempo de
 * um eventual valor defasado. A escrita nunca atualiza o cache com o valor
 * novo: apenas invalida, para que a proxima leitura busque o estado ja
 * commitado no banco.
 *
 * <p>Cada evicacao incrementa uma geracao. O service captura a geracao antes
 * de ler o banco e so grava o resultado se nada foi invalidado no meio do
 * caminho; isso evita que uma leitura lenta, iniciada antes de uma escrita,
 * grave o saldo antigo de volta no cache depois da invalidacao.
 */
@Component
public class AccountCache {

    private final Cache<Long, AccountResponse> byId;
    private final Cache<String, Long> idByOwner;
    private long generation;

    public AccountCache(
            @Value("${app.cache.accounts.max-size:1000}") long maxSize,
            @Value("${app.cache.accounts.ttl-seconds:60}") long ttlSeconds) {
        if (maxSize <= 0) {
            throw new IllegalArgumentException("app.cache.accounts.max-size must be positive");
        }
        if (ttlSeconds <= 0) {
            throw new IllegalArgumentException("app.cache.accounts.ttl-seconds must be positive");
        }
        Duration ttl = Duration.ofSeconds(ttlSeconds);
        this.byId = Caffeine.newBuilder()
                .maximumSize(maxSize)
                .expireAfterWrite(ttl)
                .build();
        this.idByOwner = Caffeine.newBuilder()
                .maximumSize(maxSize)
                .expireAfterWrite(ttl)
                .build();
    }

    public synchronized Optional<AccountResponse> findById(Long id) {
        return Optional.ofNullable(byId.getIfPresent(id));
    }

    public synchronized Optional<AccountResponse> findByOwner(String ownerSubject) {
        Long id = idByOwner.getIfPresent(ownerSubject);
        if (id == null) {
            return Optional.empty();
        }
        AccountResponse response = byId.getIfPresent(id);
        if (response == null) {
            // A entrada por id expirou antes do indice: descarta o indice orfao.
            idByOwner.invalidate(ownerSubject);
            return Optional.empty();
        }
        return Optional.of(response);
    }

    /** Geracao atual do cache, capturada antes de uma leitura no banco. */
    public synchronized long readStamp() {
        return generation;
    }

    /**
     * Grava a conta somente se nenhuma invalidacao aconteceu desde
     * {@code expectedStamp}. Devolve {@code false} quando o valor lido ficou
     * velho no meio do caminho e foi descartado.
     */
    public synchronized boolean putIfFresh(AccountResponse response, long expectedStamp) {
        if (expectedStamp != generation) {
            return false;
        }
        byId.put(response.id(), response);
        idByOwner.put(response.ownerSubject(), response.id());
        return true;
    }

    public synchronized void evict(Long id) {
        // Sempre avanca a geracao, mesmo sem entrada: uma leitura em andamento
        // desse id nao pode gravar o saldo antigo depois desta invalidacao.
        generation++;
        AccountResponse removed = byId.asMap().remove(id);
        if (removed != null) {
            idByOwner.asMap().remove(removed.ownerSubject(), id);
        }
    }

    public synchronized void clear() {
        generation++;
        byId.invalidateAll();
        idByOwner.invalidateAll();
    }
}
