export interface Account {
  id: number;
  holderName: string;
  ownerSubject: string;
  balance: number;
  createdAt: string;
}

/** Item do diretorio de outras contas, usado no seletor de destino. */
export interface AccountDirectoryEntry {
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
