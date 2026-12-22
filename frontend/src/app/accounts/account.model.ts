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
