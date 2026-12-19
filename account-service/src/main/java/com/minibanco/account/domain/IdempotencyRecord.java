package com.minibanco.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Chave de idempotencia de uma operacao concluida.
 *
 * <p>E gravada na mesma transacao do deposito/transferencia. O corpo JSON da
 * resposta fica guardado para que uma repeticao devolva exatamente o
 * resultado original, sem debitar ou creditar duas vezes.
 */
@Entity
@Table(name = "idempotency_record")
public class IdempotencyRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_subject", nullable = false, length = 255)
    private String ownerSubject;

    @Column(name = "idempotency_key", nullable = false, length = 255)
    private String idempotencyKey;

    /** SHA-256 da operacao + corpo, para detectar reuso da chave com outro pedido. */
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Lob
    @Column(name = "response_body", nullable = false)
    private String responseBody;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Construtor exigido pelo JPA. */
    protected IdempotencyRecord() {
    }

    public IdempotencyRecord(String ownerSubject, String idempotencyKey, String requestHash) {
        this.ownerSubject = ownerSubject;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        // Preenchido em complete() antes do commit; a transacao nunca commita vazio.
        this.responseBody = "";
        this.createdAt = Instant.now();
    }

    public boolean matchesRequest(String requestHash) {
        return this.requestHash.equals(requestHash);
    }

    public void complete(String responseBody) {
        this.responseBody = responseBody;
    }

    public Long getId() {
        return id;
    }

    public String getOwnerSubject() {
        return ownerSubject;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
