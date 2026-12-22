import { CurrencyPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Account } from '../accounts/account.model';
import { AccountsService } from '../accounts/accounts.service';
import { describeError } from '../core/problem-detail';
import { TransferResponse } from './transfer.model';
import { TransfersService } from './transfers.service';

@Component({
  selector: 'app-transfer',
  imports: [
    FormsModule,
    CurrencyPipe,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatIconModule,
    MatButtonModule,
  ],
  template: `
    <div class="page">
      <h2 class="page-title">Transferência</h2>
      <p class="page-subtitle">Mova dinheiro entre suas contas.</p>

      @if (error()) {
        <div class="banner error"><mat-icon>error</mat-icon><span>{{ error() }}</span></div>
      }
      @if (result(); as transfer) {
        <div class="banner notice">
          <mat-icon>check_circle</mat-icon>
          <span>
            Transferência {{ transfer.id }} de {{ transfer.amount | currency:'BRL' }}
            da conta {{ transfer.fromAccountId }} para a conta {{ transfer.toAccountId }} concluída.
          </span>
        </div>
      }

      <mat-card appearance="outlined" class="form-card">
        <mat-card-content>
          <form (ngSubmit)="submit(transferForm)" #transferForm="ngForm" class="transfer-form">
            <mat-form-field appearance="outline">
              <mat-label>Conta de origem</mat-label>
              <mat-icon matPrefix>upload</mat-icon>
              <mat-select name="fromAccountId" [(ngModel)]="fromAccountId" required>
                @for (account of accounts(); track account.id) {
                  <mat-option [value]="account.id">
                    {{ account.id }} - {{ account.holderName }} ({{ account.balance | currency:'BRL' }})
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>

            <mat-form-field appearance="outline">
              <mat-label>Conta de destino</mat-label>
              <mat-icon matPrefix>download</mat-icon>
              <mat-select name="toAccountId" [(ngModel)]="toAccountId" required>
                @for (account of accounts(); track account.id) {
                  <mat-option [value]="account.id">
                    {{ account.id }} - {{ account.holderName }} ({{ account.balance | currency:'BRL' }})
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>

            <mat-form-field appearance="outline">
              <mat-label>Valor</mat-label>
              <span matPrefix>R$&nbsp;</span>
              <input matInput type="number" name="amount" [(ngModel)]="amount" min="0.01" step="0.01" required>
            </mat-form-field>

            <button mat-flat-button type="submit">
              <mat-icon>swap_horiz</mat-icon>
              Transferir
            </button>
          </form>
        </mat-card-content>
      </mat-card>
    </div>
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

  submit(form: NgForm): void {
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
        // Limpa o formulario depois do sucesso (inclusive o estado "touched"
        // dos campos obrigatorios) e recarrega os saldos.
        form.resetForm();
        this.loadAccounts();
      },
      // Erros de negocio (saldo insuficiente, conta de outra pessoa, validacao)
      // chegam como ProblemDetail e sao mostrados aqui.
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
