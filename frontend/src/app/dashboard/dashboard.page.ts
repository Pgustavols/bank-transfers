import { Component, OnInit, inject, signal, viewChild } from '@angular/core';
import { Account, AccountMovement } from '../accounts/account.model';
import { AccountsService } from '../accounts/accounts.service';
import { AuthService } from '../core/auth.service';
import { describeError } from '../core/problem-detail';
import {
  CashAction,
  NexoMovement,
  NexoNotice,
  NexoRecipient,
  NexoShellComponent,
  NexoTransfer,
} from '../nexo/nexo-shell.component';
import { Notification } from '../notifications/notification.model';
import { NotificationsService } from '../notifications/notifications.service';
import { TransfersService } from '../transfers/transfers.service';

const currency = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
const dateTime = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' });

@Component({
  selector: 'app-dashboard',
  imports: [NexoShellComponent],
  template: `
    @if (loading()) {
      <p class="loading">Carregando sua conta…</p>
    } @else if (fatalError()) {
      <section class="load-error">
        <p>{{ fatalError() }}</p>
        <button type="button" (click)="load()">Tentar novamente</button>
      </section>
    }

    @if (account(); as acc) {
      <app-nexo-shell
        [name]="acc.holderName"
        [accountNumber]="acc.id.toString()"
        [balanceCents]="toCents(acc.balance)"
        [recipients]="recipients()"
        [movements]="movements()"
        [notices]="notices()"
        [pending]="pending()"
        [apiError]="apiError()"
        [operationStatus]="operationStatus()"
        (transferRequested)="onTransfer($event)"
        (cashRequested)="onCash($event)"
        (notificationsOpened)="onNotificationsOpened()"
        (viewChanged)="onViewChanged()"
        (logoutRequested)="auth.logout()" />
    }
  `,
  styles: `
    :host {
      display: block;
      min-height: 100dvh;
      background: #f4f7fc;
      color: #142340;
      font: 16px/1.5 system-ui, sans-serif;
    }
    .loading, .load-error {
      margin: 0;
      padding: 48px 24px;
      text-align: center;
      color: #475569;
    }
    .load-error button {
      margin-top: 12px;
      min-height: 44px;
      padding: 8px 14px;
      border: 0;
      border-radius: 8px;
      background: #1554d1;
      color: #fff;
      font: inherit;
      font-weight: 700;
      cursor: pointer;
    }
  `,
})
export class DashboardPage implements OnInit {
  private readonly accountsService = inject(AccountsService);
  private readonly transfersService = inject(TransfersService);
  private readonly notificationsService = inject(NotificationsService);
  private readonly shell = viewChild(NexoShellComponent);
  protected readonly auth = inject(AuthService);

  protected readonly account = signal<Account | null>(null);
  protected readonly recipients = signal<NexoRecipient[]>([]);
  protected readonly movements = signal<NexoMovement[]>([]);
  protected readonly notices = signal<NexoNotice[]>([]);
  protected readonly pending = signal(false);
  protected readonly apiError = signal('');
  protected readonly operationStatus = signal('');
  protected readonly loading = signal(true);
  protected readonly fatalError = signal('');

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.fatalError.set('');
    this.accountsService.ensureAccount().subscribe({
      next: (account) => {
        this.account.set(account);
        this.loading.set(false);
        this.loadRecipients();
        this.loadMovements(account.id);
      },
      error: (e) => {
        this.loading.set(false);
        this.fatalError.set(describeError(e));
      },
    });
  }

  protected loadRecipients(): void {
    this.accountsService.directory().subscribe({
      next: (entries) => this.recipients.set(
        entries.map((entry) => ({ id: entry.id, name: entry.holderName })),
      ),
      error: (e) => this.apiError.set(describeError(e)),
    });
  }

  protected loadMovements(accountId: number): void {
    this.accountsService.movements(accountId).subscribe({
      next: (items) => this.movements.set(items.map(toMovement)),
      error: (e) => this.apiError.set(describeError(e)),
    });
  }

  protected onViewChanged(): void {
    this.apiError.set('');
    this.operationStatus.set('');
  }

  protected onNotificationsOpened(): void {
    const acc = this.account();
    if (!acc) return;

    this.apiError.set('');
    this.operationStatus.set('');
    this.notificationsService.list().subscribe({
      next: (items) => this.notices.set(items.map((item) => toNotice(item, acc.id))),
      error: (e) => this.apiError.set(describeError(e)),
    });
  }

  private pendingCashKey: { signature: string; key: string } | null = null;
  private pendingTransferKey: { signature: string; key: string } | null = null;

  protected onCash(event: { action: CashAction; amount: string }): void {
    const acc = this.account();
    if (!acc || this.pending()) return;

    this.pending.set(true);
    this.apiError.set('');
    this.operationStatus.set('');

    const signature = `${acc.id}:${event.action}:${event.amount}`;
    if (this.pendingCashKey?.signature !== signature) {
      this.pendingCashKey = { signature, key: crypto.randomUUID() };
    }
    const idempotencyKey = this.pendingCashKey.key;

    const amount = Number(event.amount);
    const request = event.action === 'deposit'
      ? this.accountsService.deposit(acc.id, amount, idempotencyKey)
      : this.accountsService.withdraw(acc.id, amount, idempotencyKey);

    request.subscribe({
      next: (account) => {
        this.pendingCashKey = null;
        this.account.set(account);
        this.pending.set(false);
        this.operationStatus.set(event.action === 'deposit' ? 'Depósito realizado.' : 'Saque realizado.');
        this.shell()?.finishCash();
        this.loadMovements(account.id);
      },
      // Saldo insuficiente (422), validacao (400) e afins chegam como ProblemDetail.
      error: (e) => {
        this.pending.set(false);
        this.apiError.set(describeError(e));
      },
    });
  }

  protected onTransfer(event: NexoTransfer): void {
    const acc = this.account();
    if (!acc || this.pending()) return;

    this.pending.set(true);
    this.apiError.set('');
    this.operationStatus.set('');

    const signature = `${acc.id}:${event.recipientId}:${event.amount}`;
    if (this.pendingTransferKey?.signature !== signature) {
      this.pendingTransferKey = { signature, key: crypto.randomUUID() };
    }
    const idempotencyKey = this.pendingTransferKey.key;

    this.transfersService.transfer(acc.id, event.recipientId, Number(event.amount), idempotencyKey).subscribe({
      next: () => {
        this.pendingTransferKey = null;
        this.pending.set(false);
        this.operationStatus.set('Transferência realizada.');
        // So sai da revisao depois que o back-end confirmou.
        this.shell()?.finishTransfer();
        this.refreshAccount();
        this.loadMovements(acc.id);
      },
      error: (e) => {
        this.pending.set(false);
        this.apiError.set(describeError(e));
      },
    });
  }

  protected toCents(balance: number): number {
    return Math.round(balance * 100);
  }

  private refreshAccount(): void {
    this.accountsService.ensureAccount().subscribe({
      next: (account) => this.account.set(account),
      error: (e) => this.apiError.set(describeError(e)),
    });
  }
}

function formatDateTime(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '' : dateTime.format(date);
}

function toMovement(movement: AccountMovement): NexoMovement {
  const when = formatDateTime(movement.createdAt);
  const counterparty = movement.counterpartyName
    ? movement.counterpartyName
    : movement.counterpartyAccountId !== null
      ? `Conta #${movement.counterpartyAccountId}`
      : '';

  switch (movement.type) {
    case 'DEPOSIT':
      return {
        id: movement.id,
        title: 'Depósito',
        description: when,
        amountCents: Math.round(movement.amount * 100),
        direction: 'in',
      };
    case 'WITHDRAWAL':
      return {
        id: movement.id,
        title: 'Saque',
        description: when,
        amountCents: Math.round(movement.amount * 100),
        direction: 'out',
      };
    case 'TRANSFER_IN':
      return {
        id: movement.id,
        title: 'Transferência recebida',
        description: `${counterparty ? `De ${counterparty} · ` : ''}${when}`,
        amountCents: Math.round(movement.amount * 100),
        direction: 'in',
      };
    case 'TRANSFER_OUT':
      return {
        id: movement.id,
        title: 'Transferência enviada',
        description: `${counterparty ? `Para ${counterparty} · ` : ''}${when}`,
        amountCents: Math.round(movement.amount * 100),
        direction: 'out',
      };
  }
}

function toNotice(notification: Notification, accountId: number): NexoNotice {
  const when = formatDateTime(notification.occurredAt);
  const amount = currency.format(notification.amount);
  const incoming = notification.toAccountId === accountId;

  return {
    id: String(notification.id),
    title: `${incoming ? 'Transferência recebida' : 'Transferência enviada'} · ${amount}`,
    description: incoming
      ? `Da conta #${notification.fromAccountId} · ${when}`
      : `Para a conta #${notification.toAccountId} · ${when}`,
  };
}
