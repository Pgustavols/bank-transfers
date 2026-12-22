import { CurrencyPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { describeError } from '../core/problem-detail';
import { Account } from './account.model';
import { AccountsService } from './accounts.service';

@Component({
  selector: 'app-accounts',
  imports: [
    FormsModule,
    CurrencyPipe,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatIconModule,
    MatButtonModule,
  ],
  template: `
    <div class="page">
      <h2 class="page-title">Suas contas</h2>
      <p class="page-subtitle">Crie uma conta ou faça um depósito.</p>

      @if (error()) {
        <div class="banner error"><mat-icon>error</mat-icon><span>{{ error() }}</span></div>
      }
      @if (notice()) {
        <div class="banner notice"><mat-icon>check_circle</mat-icon><span>{{ notice() }}</span></div>
      }

      <mat-card appearance="outlined" class="form-card">
        <mat-card-content>
          <form (ngSubmit)="create(createForm)" #createForm="ngForm" class="inline-form">
            <mat-form-field appearance="outline" subscriptSizing="dynamic" class="grow">
              <mat-label>Nome do titular</mat-label>
              <mat-icon matPrefix>person_add</mat-icon>
              <input matInput name="holderName" [(ngModel)]="holderName" maxlength="100" required>
            </mat-form-field>
            <button mat-flat-button type="submit">
              <mat-icon>add</mat-icon>
              Criar conta
            </button>
          </form>
        </mat-card-content>
      </mat-card>

      @if (accounts().length === 0) {
        <div class="empty">
          <mat-icon>account_balance_wallet</mat-icon>
          <p>Nenhuma conta ainda. Crie a primeira acima.</p>
        </div>
      } @else {
        <div class="account-grid">
          @for (account of accounts(); track account.id) {
            <mat-card appearance="raised" class="account-card">
              <mat-card-header>
                <mat-icon mat-card-avatar class="account-avatar">account_balance</mat-icon>
                <mat-card-title>{{ account.holderName }}</mat-card-title>
                <mat-card-subtitle>Conta #{{ account.id }}</mat-card-subtitle>
              </mat-card-header>
              <mat-card-content>
                <div class="balance-label">Saldo disponível</div>
                <div class="balance">{{ account.balance | currency:'BRL' }}</div>
                <form (ngSubmit)="deposit(account.id, depositForm)" #depositForm="ngForm" class="deposit-form">
                  <mat-form-field appearance="outline" subscriptSizing="dynamic" class="deposit-field">
                    <mat-label>Valor do depósito</mat-label>
                    <span matPrefix>R$&nbsp;</span>
                    <input matInput type="number" min="0.01" step="0.01"
                           [name]="'deposit-' + account.id"
                           [(ngModel)]="depositValues[account.id]">
                  </mat-form-field>
                  <button mat-stroked-button type="submit">
                    <mat-icon>add</mat-icon>
                    Depositar
                  </button>
                </form>
              </mat-card-content>
            </mat-card>
          }
        </div>
      }
    </div>
  `,
})
export class AccountsPage implements OnInit {
  private readonly accountsService = inject(AccountsService);

  readonly accounts = signal<Account[]>([]);
  readonly error = signal('');
  readonly notice = signal('');
  holderName = '';
  depositValues: Record<number, number> = {};

  ngOnInit(): void {
    this.load();
  }

  create(form: NgForm): void {
    this.clearMessages();
    const holderName = this.holderName.trim();
    if (!holderName) {
      this.error.set('Informe o nome do titular.');
      return;
    }
    this.accountsService.create(holderName).subscribe({
      next: () => {
        // resetForm limpa o campo e o estado "touched", evitando a borda
        // vermelha de campo obrigatório vazio depois de criar a conta.
        form.resetForm();
        this.notice.set('Conta criada.');
        this.load();
      },
      error: (e) => this.error.set(describeError(e)),
    });
  }

  deposit(accountId: number, form: NgForm): void {
    this.clearMessages();
    const amount = Number(this.depositValues[accountId]);
    if (!Number.isFinite(amount) || amount <= 0) {
      this.error.set('Informe um valor de depósito maior que zero.');
      return;
    }
    this.accountsService.deposit(accountId, amount).subscribe({
      next: (account) => {
        form.resetForm();
        this.notice.set(`Depósito de ${amount} aplicado na conta ${account.id}.`);
        this.load();
      },
      error: (e) => this.error.set(describeError(e)),
    });
  }

  private load(): void {
    this.accountsService.list().subscribe({
      next: (accounts) => this.accounts.set(accounts),
      error: (e) => this.error.set(describeError(e)),
    });
  }

  private clearMessages(): void {
    this.error.set('');
    this.notice.set('');
  }
}
