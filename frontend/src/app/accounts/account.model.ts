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

/** Pagina do extrato devolvida por GET /accounts/{id}/movements. */
export interface MovementPage {
  content: AccountMovement[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
}

export interface MovementQuery {
  page?: number;
  size?: number;
  type?: MovementType | '';
  from?: string;
  to?: string;
}
