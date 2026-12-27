export interface TransferResponse {
  id: number;
  fromAccountId: number;
  fromHolderName: string;
  toAccountId: number;
  toHolderName: string;
  amount: number;
  createdAt: string;
}
