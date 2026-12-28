package com.minibanco.account.domain;

/**
 * Situacao operacional da conta.
 *
 * <p>{@link #FROZEN} bloqueia saidas (saque e transferencia enviada), mas
 * depositos e transferencias recebidas continuam permitidos.
 */
public enum AccountStatus {
    ACTIVE,
    FROZEN
}
