import { Component, OnDestroy, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { Subscription } from 'rxjs';
import { Account, AccountMovement, MovementPage, MovementType, Reconciliation } from '../accounts/account.model';
import { AccountsService } from '../accounts/accounts.service';
import { AuthService } from '../core/auth.service';
import { describeError } from '../core/problem-detail';
import {
  CashAction,
  NexoMovement,
  NexoMovementFilters,
  NexoNotice,
  NexoReceipt,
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
      <div class="skeleton-page" role="status" aria-live="polite" aria-busy="true">
        <span class="sr-only">Carregando sua conta…</span>
        <aside class="skeleton-sidebar" aria-hidden="true">
          <div class="skeleton sk-brand"></div>
          @for (row of skeletonRows; track row) {
            <div class="skeleton sk-nav"></div>
          }
        </aside>
        <div class="skeleton-workspace" aria-hidden="true">
          <header class="skeleton-topbar">
            <div class="skeleton sk-crumb"></div>
            <div class="skeleton sk-user"></div>
          </header>
          <main class="skeleton-main">
            <div class="skeleton sk-eyebrow"></div>
            <div class="skeleton sk-title"></div>
            <div class="skeleton sk-subtitle"></div>

            <div class="skeleton-grid">
              <section class="skeleton-card sk-balance-card">
                <div class="skeleton sk-label"></div>
                <div class="skeleton sk-balance"></div>
                <div class="skeleton sk-owner"></div>
              </section>
              <section class="skeleton-card sk-actions-card">
                <div class="skeleton sk-label"></div>
                @for (row of skeletonActions; track row) {
                  <div class="skeleton sk-action"></div>
                }
              </section>
            </div>

            <section class="skeleton-card sk-movements-card">
              <div class="skeleton sk-section-title"></div>
              <div class="skeleton sk-section-subtitle"></div>
              @for (row of skeletonRows; track row) {
                <div class="sk-movement-row">
                  <div class="skeleton sk-movement-icon"></div>
                  <div class="sk-movement-copy">
                    <div class="skeleton sk-movement-title"></div>
                    <div class="skeleton sk-movement-desc"></div>
                  </div>
                  <div class="skeleton sk-movement-amount"></div>
                </div>
              }
            </section>
          </main>
        </div>
      </div>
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
        [accountStatus]="acc.status"
        [ledgerConsistent]="reconciliation()?.consistent ?? null"
        [balanceCents]="toCents(acc.balance)"
        [movements]="movements()"
        [movementsLoading]="movementsLoading()"
        [movementPage]="movementPage()"
        [movementTotalPages]="movementTotalPages()"
        [movementTotalElements]="movementTotalElements()"
        [movementHasNext]="movementHasNext()"
        [notices]="notices()"
        [noticesLoading]="noticesLoading()"
        [unreadCount]="unreadCount()"
        [receipt]="receipt()"
        [pending]="pending()"
        [apiError]="apiError()"
        [operationStatus]="operationStatus()"
        (transferRequested)="onTransfer($event)"
        (cashRequested)="onCash($event)"
        (notificationsOpened)="onNotificationsOpened()"
        (notificationsRefreshRequested)="onNotificationsRefresh()"
        (noticeReadRequested)="onNoticeRead($event)"
        (movementFiltersChanged)="onMovementFiltersChanged($event)"
        (movementPageChange)="onMovementPageChange($event)"
        (receiptClosed)="receipt.set(null)"
        (accountStatusToggled)="onAccountStatusToggle()"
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
    .sr-only {
      position: absolute;
      width: 1px;
      height: 1px;
      padding: 0;
      margin: -1px;
      overflow: hidden;
      clip: rect(0, 0, 0, 0);
      white-space: nowrap;
      border: 0;
    }
    .load-error {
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
    .skeleton-page {
      display: flex;
      min-height: 100dvh;
      background: #f4f7fc;
    }
    .skeleton-sidebar {
      display: flex;
      flex: 0 0 236px;
      flex-direction: column;
      gap: 12px;
      padding: 26px 16px;
      border-right: 1px solid #e7edf6;
      background: #fff;
    }
    .skeleton-workspace {
      display: flex;
      flex: 1;
      flex-direction: column;
      min-width: 0;
    }
    .skeleton-topbar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      min-height: 72px;
      padding: 12px 36px;
      border-bottom: 1px solid #e7edf6;
      background: #fff;
    }
    .skeleton-main {
      display: grid;
      gap: 18px;
      padding: 32px 36px;
    }
    .skeleton-grid {
      display: grid;
      grid-template-columns: minmax(0, 1.35fr) minmax(280px, 0.9fr);
      gap: 18px;
    }
    .skeleton-card {
      display: grid;
      gap: 14px;
      padding: 24px;
      border: 1px solid #e7edf6;
      border-radius: 18px;
      background: #fff;
    }
    .sk-brand { width: 120px; height: 30px; margin-bottom: 22px; border-radius: 9px; }
    .sk-nav { width: 100%; height: 38px; border-radius: 11px; }
    .sk-crumb { width: 160px; height: 14px; }
    .sk-user { width: 210px; height: 36px; border-radius: 10px; }
    .sk-eyebrow { width: 92px; height: 12px; }
    .sk-title { width: min(340px, 70%); height: 34px; border-radius: 10px; }
    .sk-subtitle { width: min(460px, 85%); height: 16px; }
    .sk-label { width: 130px; height: 14px; }
    .sk-balance { width: 210px; height: 40px; margin-top: 10px; border-radius: 10px; }
    .sk-owner { width: 180px; height: 34px; margin-top: 22px; border-radius: 10px; }
    .sk-action { width: 100%; height: 64px; border-radius: 12px; }
    .sk-section-title { width: 210px; height: 20px; }
    .sk-section-subtitle { width: 280px; height: 14px; }
    .sk-movement-row {
      display: flex;
      align-items: center;
      gap: 12px;
      min-height: 42px;
      padding-top: 10px;
      border-top: 1px solid #eef2f8;
    }
    .sk-movement-icon { flex: none; width: 34px; height: 34px; border-radius: 50%; }
    .sk-movement-copy { display: grid; flex: 1; gap: 7px; }
    .sk-movement-title { width: 42%; height: 12px; }
    .sk-movement-desc { width: 28%; height: 10px; }
    .sk-movement-amount { width: 84px; height: 14px; }
    .sk-balance-card, .sk-actions-card, .sk-movements-card { min-height: 190px; }
    .skeleton {
      background: linear-gradient(90deg, #e9eff8 25%, #f4f7fc 37%, #e9eff8 63%);
      background-size: 400% 100%;
      animation: skeleton-shimmer 1.35s ease-in-out infinite;
    }
    @keyframes skeleton-shimmer {
      0% { background-position: 100% 50%; }
      100% { background-position: 0 50%; }
    }
    @media (max-width: 900px) {
      .skeleton-sidebar { display: none; }
      .skeleton-grid { grid-template-columns: 1fr; }
      .skeleton-topbar, .skeleton-main { padding-inline: 20px; }
    }
    @media (prefers-reduced-motion: reduce) {
      .skeleton { animation: none; }
    }
  `,
})
export class DashboardPage implements OnInit, OnDestroy {
  private readonly accountsService = inject(AccountsService);
  private readonly transfersService = inject(TransfersService);
  private readonly notificationsService = inject(NotificationsService);
  private readonly shell = viewChild(NexoShellComponent);
  protected readonly auth = inject(AuthService);

  protected readonly account = signal<Account | null>(null);
  protected readonly reconciliation = signal<Reconciliation | null>(null);
  protected readonly movements = signal<NexoMovement[]>([]);
  protected readonly movementPage = signal(0);
  protected readonly movementTotalPages = signal(0);
  protected readonly movementTotalElements = signal(0);
  protected readonly movementHasNext = signal(false);
  protected readonly movementFilters = signal<NexoMovementFilters>({ type: '', from: '', to: '' });
  protected readonly notices = signal<NexoNotice[]>([]);
  protected readonly unreadCount = computed(
    () => this.notices().filter((notice) => !notice.read).length,
  );
  protected readonly receipt = signal<NexoReceipt | null>(null);
  protected readonly movementsLoading = signal(false);
  protected readonly noticesLoading = signal(false);
  private streamSubscription: Subscription | null = null;
  private streamStarted = false;
  protected readonly pending = signal(false);
  protected readonly apiError = signal('');
  protected readonly operationStatus = signal('');
  protected readonly loading = signal(true);
  protected readonly fatalError = signal('');
  protected readonly skeletonRows = [1, 2, 3, 4];
  protected readonly skeletonActions = [1, 2, 3];

  ngOnInit(): void {
    this.load();
  }

  ngOnDestroy(): void {
    this.streamSubscription?.unsubscribe();
  }

  protected load(): void {
    this.loading.set(true);
    this.fatalError.set('');
    this.accountsService.ensureAccount().subscribe({
      next: (account) => {
        this.account.set(account);
        this.loading.set(false);
        this.loadMovements(account.id);
        this.loadReconciliation(account.id);
        this.loadNotifications();
        this.startNotificationStream();
      },
      error: (e) => {
        this.loading.set(false);
        this.fatalError.set(describeError(e));
      },
    });
  }

  private startNotificationStream(): void {
    if (this.streamStarted) {
      return;
    }
    this.streamStarted = true;
    this.streamSubscription = this.notificationsService.stream().subscribe({
      next: (notification) => this.onNotificationReceived(notification),
    });
  }

  private onNotificationReceived(notification: Notification): void {
    const acc = this.account();
    if (!acc) {
      return;
    }
    const incoming = toNotice(notification, acc.id);
    this.notices.update((items) => {
      const existing = items.find((item) => item.id === incoming.id);
      const next = existing?.read ? { ...incoming, read: true } : incoming;
      return [next, ...items.filter((item) => item.id !== incoming.id)];
    });
    if (notification.fromAccountId === acc.id || notification.toAccountId === acc.id) {
      this.refreshAccount();
      this.loadMovements(acc.id);
    }
  }

  protected onNoticeRead(id: string): void {
    const numericId = Number(id);
    if (!Number.isFinite(numericId)) {
      return;
    }
    this.notificationsService.markRead(numericId).subscribe({
      next: (notification) => {
        this.notices.update((items) => items.map((item) =>
          item.id === String(notification.id) ? { ...item, read: true } : item,
        ));
      },
      error: (e) => this.apiError.set(describeError(e)),
    });
  }

  protected loadMovements(accountId: number, page = this.movementPage()): void {
    const filters = this.movementFilters();
    this.movementsLoading.set(true);
    this.accountsService.movements(accountId, {
      page,
      size: 10,
      type: filters.type as MovementType | '',
      from: startOfDayIso(filters.from),
      to: endOfDayIso(filters.to),
    }).subscribe({
      next: (result: MovementPage) => {
        this.movements.set(result.content.map(toMovement));
        this.movementPage.set(result.page);
        this.movementTotalPages.set(result.totalPages);
        this.movementTotalElements.set(result.totalElements);
        this.movementHasNext.set(result.hasNext);
        this.movementsLoading.set(false);
      },
      error: (e) => {
        this.movementsLoading.set(false);
        this.apiError.set(describeError(e));
      },
    });
  }

  protected onMovementFiltersChanged(filters: NexoMovementFilters): void {
    this.movementFilters.set(filters);
    this.apiError.set('');
    const acc = this.account();
    if (acc) {
      this.loadMovements(acc.id, 0);
    }
  }

  protected onMovementPageChange(page: number): void {
    const acc = this.account();
    if (acc && page >= 0) {
      this.loadMovements(acc.id, page);
    }
  }

  protected onViewChanged(): void {
    this.apiError.set('');
    this.operationStatus.set('');
  }

  protected onNotificationsOpened(): void {
    this.loadNotifications();
  }

  protected onNotificationsRefresh(): void {
    this.loadNotifications();
  }

  private loadNotifications(): void {
    const acc = this.account();
    if (!acc) return;

    this.apiError.set('');
    this.operationStatus.set('');
    this.noticesLoading.set(true);
    this.notificationsService.list().subscribe({
      next: (items) => {
        this.notices.set(items.map((item) => toNotice(item, acc.id)));
        this.noticesLoading.set(false);
      },
      error: (e) => {
        this.noticesLoading.set(false);
        this.apiError.set(describeError(e));
      },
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
        this.loadReconciliation(account.id);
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
      next: (transfer) => {
        this.pendingTransferKey = null;
        this.pending.set(false);
        this.operationStatus.set('Transferência realizada.');
        this.receipt.set({
          id: transfer.id,
          occurredAt: transfer.createdAt,
          amountCents: Math.round(transfer.amount * 100),
          fromName: transfer.fromHolderName ?? acc.holderName,
          fromAccountId: transfer.fromAccountId,
          toName: transfer.toHolderName ?? `Conta #${transfer.toAccountId}`,
          toAccountId: transfer.toAccountId,
        });
        // So sai da revisao depois que o back-end confirmou.
        this.shell()?.finishTransfer();
        this.refreshAccount();
        this.loadMovements(acc.id, 0);
        this.loadReconciliation(acc.id);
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

  protected onAccountStatusToggle(): void {
    const acc = this.account();
    if (!acc || this.pending()) return;
    this.pending.set(true);
    this.apiError.set('');
    this.operationStatus.set('');
    const request = acc.status === 'FROZEN'
      ? this.accountsService.activate(acc.id)
      : this.accountsService.freeze(acc.id);
    request.subscribe({
      next: (account) => {
        this.account.set(account);
        this.pending.set(false);
        this.operationStatus.set(
          account.status === 'FROZEN'
            ? 'Conta congelada: saques e transferências enviadas estão bloqueados.'
            : 'Conta reativada: operações liberadas.',
        );
      },
      error: (e) => {
        this.pending.set(false);
        this.apiError.set(describeError(e));
      },
    });
  }

  private loadReconciliation(accountId: number): void {
    this.accountsService.reconciliation(accountId).subscribe({
      next: (result) => this.reconciliation.set(result),
      error: () => this.reconciliation.set(null),
    });
  }

  private refreshAccount(): void {
    this.accountsService.ensureAccount().subscribe({
      next: (account) => {
        this.account.set(account);
        this.loadReconciliation(account.id);
      },
      error: (e) => this.apiError.set(describeError(e)),
    });
  }
}

function formatDateTime(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '' : dateTime.format(date);
}

function startOfDayIso(value: string): string | undefined {
  if (!value) return undefined;
  const date = new Date(`${value}T00:00:00`);
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString();
}

function endOfDayIso(value: string): string | undefined {
  if (!value) return undefined;
  const date = new Date(`${value}T23:59:59.999`);
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString();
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
    read: notification.readAt !== null,
  };
}
