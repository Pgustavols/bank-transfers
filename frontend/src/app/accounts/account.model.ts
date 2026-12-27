export interface Account {
  id: number;
  holderName: string;
  ownerSubject: string;
  balance: number;
  createdAt: string;
}

/** Destinatario retornado pela busca pontual por chave (id + titular). */
export interface AccountLookupResult {
  id: number;
  holderName: string;
}

export type MovementType = 'DEPOSIT' | 'WITHDRAWAL' | 'TRANSFER_IN' | 'TRANSFER_OUT';

/** Linha do historico de movimentacoes da conta. */
export interface AccountMovement {
  id: number;
  type: MovementType;
  amount: number;
  counterpartyAccountId: number | null;
  counterpartyName: string | null;
  createdAt: string;
}
