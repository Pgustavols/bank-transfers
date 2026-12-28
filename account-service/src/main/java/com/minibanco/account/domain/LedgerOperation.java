package com.minibanco.account.domain;

/** Tipo de operacao que originou um lancamento no ledger. */
public enum LedgerOperation {
    DEPOSIT,
    WITHDRAWAL,
    TRANSFER,
    OPENING_BALANCE
}
