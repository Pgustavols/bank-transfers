package com.minibanco.account.cache;

import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.domain.AccountStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountCacheTest {

    private static AccountResponse account(long id, String owner, String balance) {
        return new AccountResponse(id, "Titular", owner, new BigDecimal(balance), AccountStatus.ACTIVE,
                Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void shouldStoreAndFindByIdAndOwner() {
        AccountCache cache = new AccountCache(10, 60);
        AccountResponse response = account(1L, "user-1", "100.00");

        assertTrue(cache.putIfFresh(response, cache.readStamp()));

        assertTrue(cache.findById(1L).isPresent());
        assertTrue(cache.findByOwner("user-1").isPresent());
        assertTrue(cache.findByOwner("user-2").isEmpty());
    }

    @Test
    void shouldEvictByIdAndOwnerIndex() {
        AccountCache cache = new AccountCache(10, 60);
        cache.putIfFresh(account(1L, "user-1", "100.00"), cache.readStamp());

        cache.evict(1L);

        assertTrue(cache.findById(1L).isEmpty());
        assertTrue(cache.findByOwner("user-1").isEmpty());
    }

    @Test
    void shouldDiscardValueReadBeforeAnEviction() {
        AccountCache cache = new AccountCache(10, 60);
        long stampBeforeDatabaseRead = cache.readStamp();

        // Uma escrita commitou e invalidou o cache enquanto a leitura lenta
        // ainda trazia o saldo antigo do banco.
        cache.evict(1L);

        assertFalse(cache.putIfFresh(account(1L, "user-1", "50.00"), stampBeforeDatabaseRead));
        assertTrue(cache.findById(1L).isEmpty());
    }

    @Test
    void shouldInvalidateEvenWhenIdIsNotCached() {
        AccountCache cache = new AccountCache(10, 60);
        long stamp = cache.readStamp();

        cache.evict(1L);

        assertFalse(cache.putIfFresh(account(1L, "user-1", "50.00"), stamp));
    }

    @Test
    void shouldClearAllEntries() {
        AccountCache cache = new AccountCache(10, 60);
        cache.putIfFresh(account(1L, "user-1", "50.00"), cache.readStamp());

        cache.clear();

        assertTrue(cache.findById(1L).isEmpty());
        assertTrue(cache.findByOwner("user-1").isEmpty());
    }

    @Test
    void shouldRejectNonPositiveConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new AccountCache(0, 60));
        assertThrows(IllegalArgumentException.class, () -> new AccountCache(10, 0));
    }
}
