package com.minibanco.account.service;

import com.minibanco.account.domain.IdempotencyRecord;
import com.minibanco.account.exception.IdempotencyKeyConflictException;
import com.minibanco.account.exception.InvalidIdempotencyKeyException;
import com.minibanco.account.repository.IdempotencyRecordRepository;
import com.minibanco.account.security.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Executa operacoes que movimentam dinheiro no maximo uma vez por chave.
 *
 * <p>O registro da chave e a operacao (debito/credito) rodam na mesma
 * transacao. Se a operacao falhar, o registro tambem e desfeito. Quando duas
 * requisicoes com a mesma chave chegam juntas, a constraint unica do banco
 * decide uma vencedora; a perdedora rele o resultado ja commitado e o devolve.
 */
@Service
public class IdempotencyService {

    private static final int MAX_KEY_LENGTH = 255;

    private final IdempotencyRecordRepository repository;
    private final CurrentUser currentUser;
    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;

    public IdempotencyService(IdempotencyRecordRepository repository,
                              CurrentUser currentUser,
                              JsonMapper jsonMapper,
                              PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.currentUser = currentUser;
        this.jsonMapper = jsonMapper;
        // Programmatic transaction: precisamos capturar a violacao de
        // unicidade fora da transacao para reler o resultado da vencedora.
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Executa {@code operation} ou devolve o resultado ja gravado para a chave.
     *
     * @param idempotencyKey valor do header Idempotency-Key
     * @param requestFingerprint dados que identificam a requisicao (operacao + corpo)
     * @param responseType tipo do DTO para reconstruir a resposta original
     * @param operation operacao de negocio a executar apenas na primeira vez
     */
    public <T> T execute(String idempotencyKey,
                         String requestFingerprint,
                         Class<T> responseType,
                         Supplier<T> operation) {
        String key = validateKey(idempotencyKey);
        String owner = currentUser.subject();
        String requestHash = sha256(requestFingerprint);

        try {
            T response = transactionTemplate.execute(status -> {
                Optional<IdempotencyRecord> existing =
                        repository.findByOwnerSubjectAndIdempotencyKey(owner, key);
                if (existing.isPresent()) {
                    return replay(existing.get(), requestHash, responseType);
                }

                // Reivindica a chave antes de movimentar o saldo. A transacao
                // fica aberta ate o commit; outra requisicao igual espera aqui.
                IdempotencyRecord record = repository.saveAndFlush(
                        new IdempotencyRecord(owner, key, requestHash));

                T result = operation.get();
                record.complete(serialize(result));
                return result;
            });
            if (response == null) {
                throw new IllegalStateException("Idempotent operation returned no response");
            }
            return response;
        } catch (DataIntegrityViolationException ex) {
            // A vencedora commitou enquanto esperavamos a constraint unica.
            // O rollback desta tentativa ja aconteceu; agora lemos o resultado.
            Optional<IdempotencyRecord> existing =
                    repository.findByOwnerSubjectAndIdempotencyKey(owner, key);
            if (existing.isPresent()) {
                return replay(existing.get(), requestHash, responseType);
            }
            // Nao era corrida de idempotencia (ex.: outra constraint do banco).
            throw ex;
        }
    }

    private <T> T replay(IdempotencyRecord record, String requestHash, Class<T> responseType) {
        if (!record.matchesRequest(requestHash)) {
            throw new IdempotencyKeyConflictException();
        }
        return deserialize(record.getResponseBody(), responseType);
    }

    private static String validateKey(String key) {
        if (key == null || key.isBlank()) {
            throw new InvalidIdempotencyKeyException("Idempotency-Key header is required");
        }
        if (key.length() > MAX_KEY_LENGTH) {
            throw new InvalidIdempotencyKeyException(
                    "Idempotency-Key must have at most " + MAX_KEY_LENGTH + " characters");
        }
        return key;
    }

    private String serialize(Object response) {
        try {
            return jsonMapper.writeValueAsString(response);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize idempotent response", ex);
        }
    }

    private <T> T deserialize(String responseBody, Class<T> responseType) {
        try {
            return jsonMapper.readValue(responseBody, responseType);
        } catch (Exception ex) {
            throw new IllegalStateException("Stored idempotent response is invalid", ex);
        }
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
