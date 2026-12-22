import { CurrencyPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Account } from '../accounts/account.model';
import { AccountsService } from '../accounts/accounts.service';
import { describeError } from '../core/problem-detail';
import { TransferResponse } from './transfer.model';
import { TransfersService } from './transfers.service';

@Component({
  selector: 'app-transfer',
  imports: [FormsModule, CurrencyPipe],
  template: `
    <section class="card">
      <h2>Transferencia</h2>

      @if (error()) { <p class="error">{{ error() }}</p> }
      @if (result(); as transfer) {
        <p class="notice">
          Transferencia {{ transfer.id }} de {{ transfer.amount | currency:'BRL' }}
          da conta {{ transfer.fromAccountId }} para a conta {{ transfer.toAccountId }} concluida.
        </p>
      }

      <form (ngSubmit)="submit()" class="column">
        <label>Conta de origem
          <select name="fromAccountId" [(ngModel)]="fromAccountId" required>
            <option [ngValue]="null" disabled>Selecione</option>
            @for (account of accounts(); track account.id) {
              <option [ngValue]="account.id">
                {{ account.id }} - {{ account.holderName }} ({{ account.balance | currency:'BRL' }})
              </option>
            }
          </select>
        </label>

        <label>Conta de destino
          <select name="toAccountId" [(ngModel)]="toAccountId" required>
            <option [ngValue]="null" disabled>Selecione</option>
            @for (account of accounts(); track account.id) {
              <option [ngValue]="account.id">
                {{ account.id }} - {{ account.holderName }} ({{ account.balance | currency:'BRL' }})
              </option>
            }
          </select>
        </label>

        <label>Valor
          <input type="number" name="amount" [(ngModel)]="amount" min="0.01" step="0.01" placeholder="0,00" required>
        </label>

        <button type="submit">Transferir</button>
      </form>
    </section>
  `,
})
export class TransferPage implements OnInit {
  private readonly accountsService = inject(AccountsService);
  private readonly transfersService = inject(TransfersService);

  readonly accounts = signal<Account[]>([]);
  readonly error = signal('');
  readonly result = signal<TransferResponse | null>(null);
  fromAccountId: number | null = null;
  toAccountId: number | null = null;
  amount: number | null = null;

  ngOnInit(): void {
    this.loadAccounts();
  }

  submit(): void {
    this.error.set('');
    this.result.set(null);

    if (this.fromAccountId === null || this.toAccountId === null) {
      this.error.set('Selecione as contas de origem e destino.');
      return;
    }
    if (this.fromAccountId === this.toAccountId) {
      this.error.set('As contas de origem e destino precisam ser diferentes.');
      return;
    }
    const amount = Number(this.amount);
    if (!Number.isFinite(amount) || amount <= 0) {
      this.error.set('Informe um valor maior que zero.');
      return;
    }

    this.transfersService.transfer(this.fromAccountId, this.toAccountId, amount).subscribe({
      next: (transfer) => {
        this.result.set(transfer);
        this.amount = null;
        this.loadAccounts();
      },
      // Erros de negocio (saldo insuficiente = 409, conta de outra pessoa = 403,
      // validacao = 400) chegam como ProblemDetail e sao mostrados aqui.
      error: (e) => this.error.set(describeError(e)),
    });
  }

  private loadAccounts(): void {
    this.accountsService.list().subscribe({
      next: (accounts) => this.accounts.set(accounts),
      error: (e) => this.error.set(describeError(e)),
    });
  }
}
