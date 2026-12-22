export interface Notification {
  id: number;
  transferId: number;
  fromAccountId: number;
  toAccountId: number;
  amount: number;
  occurredAt: string;
  receivedAt: string;
}
