export interface Notification {
  id: number;
  transferId: number;
  fromAccountId: number;
  toAccountId: number;
  fromOwnerSubject?: string | null;
  toOwnerSubject?: string | null;
  amount: number;
  occurredAt: string;
  receivedAt: string;
  readAt: string | null;
}
