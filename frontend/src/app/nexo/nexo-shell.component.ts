import { CurrencyPipe } from '@angular/common';
import { Component, EventEmitter, Input, Output, inject, signal } from '@angular/core';
import { FormBuilder, FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { AccountStatus } from '../accounts/account.model';
import { AccountsService } from '../accounts/accounts.service';
import { describeError } from '../core/problem-detail';

const amountFormatter = new Intl.NumberFormat('pt-BR', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});
const currencyFormatter = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
const dateTimeFormatter = new Intl.DateTimeFormat('pt-BR', {
  dateStyle: 'short',
  timeStyle: 'medium',
});

function formatDateTimeFull(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '' : dateTimeFormatter.format(date);
}

type View = 'conta' | 'transferencia' | 'notificacoes';
export type CashAction = 'deposit' | 'withdraw';

/** Destinatario resolvido pela busca por chave: so id e nome do titular. */
export interface NexoRecipient {
  id: number;
  name: string;
}

interface TransferReview {
  recipient: NexoRecipient;
  key: string;
  cents: number;
}

export interface NexoNotice {
  id: string;
  title: string;
  description: string;
  read: boolean;
}

export interface NexoMovementFilters {
  type: string;
  from: string;
  to: string;
}

export interface NexoReceipt {
  id: number;
  occurredAt: string;
  amountCents: number;
  fromName: string;
  fromAccountId: number;
  toName: string;
  toAccountId: number;
}

export interface NexoMovement {
  id: number;
  title: string;
  description: string;
  amountCents: number;
  direction: 'in' | 'out';
}

/** Pedido de transferencia para o componente pai chamar a API. */
export interface NexoTransfer {
  recipientId: number;
  amount: string;
}

@Component({
  selector: 'app-nexo-shell',
  standalone: true,
  imports: [CurrencyPipe, ReactiveFormsModule],
  templateUrl: './nexo-shell.component.html',
  styleUrl: './nexo-shell.component.css',
})
export class NexoShellComponent {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly accounts = inject(AccountsService);

  @Input({ required: true }) name = '';
  @Input({ required: true }) accountNumber = '';
  @Input({ required: true }) balanceCents = 0;
  @Input() accountStatus: AccountStatus = 'ACTIVE';
  @Input() ledgerConsistent: boolean | null = null;
  @Input() movements: NexoMovement[] = [];
  @Input() movementsLoading = false;
  @Input() movementPage = 0;
  @Input() movementTotalPages = 0;
  @Input() movementTotalElements = 0;
  @Input() movementHasNext = false;
  @Input() notices: NexoNotice[] = [];
  @Input() noticesLoading = false;
  @Input() unreadCount = 0;
  @Input() receipt: NexoReceipt | null = null;
  @Input() pending = false;
  @Input() apiError = '';
  @Input() operationStatus = '';

  @Output() transferRequested = new EventEmitter<NexoTransfer>();
  @Output() cashRequested = new EventEmitter<{ action: CashAction; amount: string }>();
  @Output() notificationsOpened = new EventEmitter<void>();
  @Output() notificationsRefreshRequested = new EventEmitter<void>();
  @Output() noticeReadRequested = new EventEmitter<string>();
  @Output() movementFiltersChanged = new EventEmitter<NexoMovementFilters>();
  @Output() movementPageChange = new EventEmitter<number>();
  @Output() receiptClosed = new EventEmitter<void>();
  @Output() accountStatusToggled = new EventEmitter<void>();
  @Output() logoutRequested = new EventEmitter<void>();
  @Output() viewChanged = new EventEmitter<void>();

  readonly skeletonRows = [1, 2, 3, 4, 5];

  readonly views: { id: View; label: string }[] = [
    { id: 'conta', label: 'Minha conta' },
    { id: 'transferencia', label: 'Transferência' },
    { id: 'notificacoes', label: 'Notificações' },
  ];

  view: View = 'conta';
  cashAction: CashAction | null = null;
  readonly review = signal<TransferReview | null>(null);
  readonly validationError = signal('');
  readonly lookupPending = signal(false);
  readonly receiptFeedback = signal('');
  showBalance = true;
  movementType = '';
  movementFrom = '';
  movementTo = '';
  private lookupSequence = 0;

  readonly transferForm = this.fb.group({
    recipientKey: ['', Validators.required],
    amount: ['', Validators.required],
  });
  readonly cashForm = this.fb.group({
    amount: ['', Validators.required],
  });

  get greetingName(): string {
    const trimmed = this.name.trim();
    return trimmed ? trimmed.split(/\s+/)[0] : '';
  }

  get initials(): string {
    return this.initialsOf(this.name);
  }

  get currentViewLabel(): string {
    return this.views.find((item) => item.id === this.view)?.label ?? '';
  }

  get isFrozen(): boolean {
    return this.accountStatus === 'FROZEN';
  }

  initialsOf(name: string): string {
    return name
      .trim()
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((part) => part[0]?.toUpperCase() ?? '')
      .join('') || '?';
  }

  accountSuffix(id: number): string {
    return String(id).padStart(4, '0');
  }

  /**
   * Mantem o valor como moeda pt-BR enquanto o usuario digita: os digitos sao
   * lidos como centavos e o campo sempre exibe virgula decimal e duas casas.
   */
  onAmountInput(control: FormControl<string>, event: Event): void {
    const input = event.target as HTMLInputElement;
    const digits = input.value.replace(/\D/g, '').slice(0, 15);
    const cents = digits ? Number(digits) : 0;
    const formatted = cents > 0 ? amountFormatter.format(cents / 100) : '';
    control.setValue(formatted, { emitEvent: false });
    input.value = formatted;
  }

  clearValidationError(): void {
    this.validationError.set('');
  }

  applyMovementFilters(): void {
    this.receiptFeedback.set('');
    this.movementFiltersChanged.emit({
      type: this.movementType,
      from: this.movementFrom,
      to: this.movementTo,
    });
  }

  clearMovementFilters(): void {
    this.movementType = '';
    this.movementFrom = '';
    this.movementTo = '';
    this.movementFiltersChanged.emit({ type: '', from: '', to: '' });
  }

  copyReceipt(): void {
    if (!this.receipt) return;
    const text = this.receiptText(this.receipt);
    if (navigator.clipboard?.writeText) {
      navigator.clipboard.writeText(text)
        .then(() => this.receiptFeedback.set('Comprovante copiado.'))
        .catch(() => this.receiptFeedback.set('Não foi possível copiar neste navegador.'));
    } else {
      this.receiptFeedback.set('Cópia não disponível neste navegador.');
    }
  }

  downloadReceipt(): void {
    if (!this.receipt) return;
    const blob = new Blob([this.receiptText(this.receipt)], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `comprovante-transferencia-${this.receipt.id}.txt`;
    link.click();
    URL.revokeObjectURL(url);
    this.receiptFeedback.set('Comprovante baixado.');
  }

  private receiptText(receipt: NexoReceipt): string {
    const when = formatDateTimeFull(receipt.occurredAt);
    const amount = currencyFormatter.format(receipt.amountCents / 100);
    return [
      'Nexo - Comprovante de transferência',
      '',
      `ID da transação: ${receipt.id}`,
      `Data e hora: ${when}`,
      `Valor: ${amount}`,
      `Pagador: ${receipt.fromName} (Conta #${receipt.fromAccountId})`,
      `Recebedor: ${receipt.toName} (Conta #${receipt.toAccountId})`,
      '',
      'Documento gerado pelo ambiente demonstrativo da Nexo.',
    ].join('\n');
  }

  formatReceiptDate(value: string): string {
    return formatDateTimeFull(value);
  }

  open(view: View): void {
    if (this.pending) return;
    this.view = view;
    this.cancelLookup();
    this.review.set(null);
    this.cashAction = null;
    this.validationError.set('');
    this.viewChanged.emit();
    if (view === 'notificacoes') this.notificationsOpened.emit();
  }

  openCash(action: CashAction): void {
    if (action === 'withdraw' && this.isFrozen) {
      this.validationError.set('Conta congelada. Reative a conta para sacar.');
      return;
    }
    this.cashAction = this.cashAction === action ? null : action;
    this.cashForm.reset({ amount: '' });
    this.validationError.set('');
  }

  closeCash(): void {
    if (this.pending) return;
    this.cashAction = null;
    this.validationError.set('');
    this.cashForm.reset({ amount: '' });
  }

  backToEdit(): void {
    if (this.pending) return;
    this.cancelLookup();
    this.review.set(null);
    this.validationError.set('');
  }

  reviewTransfer(): void {
    if (this.pending || this.lookupPending()) return;
    this.validationError.set('');
    if (this.isFrozen) {
      this.validationError.set('Conta congelada. Reative a conta para transferir.');
      return;
    }

    const { recipientKey, amount } = this.transferForm.getRawValue();
    const key = recipientKey.trim();
    if (!key) {
      this.validationError.set('Informe o e-mail ou usuário do destinatário.');
      return;
    }

    const cents = this.parseCents(amount);
    if (cents === null) {
      this.validationError.set('Informe um valor válido, como 150,00.');
      return;
    }
    if (cents > this.balanceCents) {
      this.validationError.set('O valor é maior que o saldo disponível.');
      return;
    }

    const sequence = ++this.lookupSequence;
    this.lookupPending.set(true);
    this.accounts.lookup(key).subscribe({
      next: (result) => {
        if (sequence !== this.lookupSequence) return;
        this.lookupPending.set(false);
        this.review.set({
          recipient: { id: result.id, name: result.holderName },
          key,
          cents,
        });
      },
      error: (e) => {
        if (sequence !== this.lookupSequence) return;
        this.lookupPending.set(false);
        this.validationError.set(describeError(e));
      },
    });
  }

  confirmTransfer(): void {
    const details = this.review();
    if (!details || this.pending || this.lookupPending()) return;
    this.transferRequested.emit({
      recipientId: details.recipient.id,
      amount: this.decimal(details.cents),
    });
  }

  submitCash(): void {
    if (!this.cashAction || this.pending) return;
    if (this.cashAction === 'withdraw' && this.isFrozen) {
      this.validationError.set('Conta congelada. Reative a conta para sacar.');
      return;
    }
    const { amount } = this.cashForm.getRawValue();
    const cents = this.parseCents(amount);

    if (cents === null) {
      this.validationError.set('Informe um valor válido, como 150,00.');
      return;
    }
    if (this.cashAction === 'withdraw' && cents > this.balanceCents) {
      this.validationError.set('O valor é maior que o saldo disponível.');
      return;
    }

    this.validationError.set('');
    this.cashRequested.emit({
      action: this.cashAction,
      amount: this.decimal(cents),
    });
  }

  // Chame apenas após o back-end confirmar a transferência.
  // Não usa open() porque o input pending ainda pode estar true neste tick.
  finishTransfer(): void {
    this.cancelLookup();
    this.review.set(null);
    this.transferForm.reset({ recipientKey: '', amount: '' });
    this.view = 'conta';
    this.validationError.set('');
  }

  private cancelLookup(): void {
    this.lookupSequence++;
    this.lookupPending.set(false);
  }

  // Chame apenas após o back-end confirmar o depósito ou o saque.
  finishCash(): void {
    this.cashAction = null;
    this.cashForm.reset({ amount: '' });
  }

  private parseCents(input: string): number | null {
    const value = input.trim();
    if (!value) return null;

    const normalized = value.includes(',')
      ? value.replace(/\./g, '').replace(',', '.')
      : value;
    if (!/^\d+(\.\d{1,2})?$/.test(normalized)) return null;

    const [whole, fraction = ''] = normalized.split('.');
    const cents = Number(whole) * 100 + Number(fraction.padEnd(2, '0'));
    return Number.isSafeInteger(cents) && cents > 0 ? cents : null;
  }

  private decimal(cents: number): string {
    return `${Math.trunc(cents / 100)}.${String(cents % 100).padStart(2, '0')}`;
  }
}
