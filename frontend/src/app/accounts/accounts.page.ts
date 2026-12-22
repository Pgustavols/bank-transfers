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
      <h2 class="page-title">Minha conta</h2>
      <p class="page-subtitle">
        Sua conta é criada automaticamente no primeiro acesso. Aqui você deposita e saca.
      </p>

      @if (error()) {
        <div class="banner error"><mat-icon>error</mat-icon><span>{{ error() }}</span></div>
      }
      @if (notice()) {
        <div class="banner notice"><mat-icon>check_circle</mat-icon><span>{{ notice() }}</span></div>
      }

      @if (account(); as acc) {
        <mat-card appearance="raised" class="account-card">
          <mat-card-header>
            <mat-icon mat-card-avatar class="account-avatar">account_balance</mat-icon>
            <mat-card-title>{{ acc.holderName }}</mat-card-title>
            <mat-card-subtitle>Conta #{{ acc.id }}</mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            <div class="balance-label">Saldo disponível</div>
            <div class="balance">{{ acc.balance | currency:'BRL' }}</div>

            <div class="money-actions">
              <form (ngSubmit)="deposit(acc.id, depositForm)" #depositForm="ngForm" class="money-form">
                <mat-form-field appearance="outline" subscriptSizing="dynamic" class="money-field">
                  <mat-label>Valor do depósito</mat-label>
                  <span matPrefix>R$&nbsp;</span>
                  <input matInput type="number" name="depositAmount" min="0.01" step="0.01"
                         [(ngModel)]="depositValue">
                </mat-form-field>
                <button mat-flat-button type="submit">
                  <mat-icon>add</mat-icon>
                  Depositar
                </button>
              </form>

              <form (ngSubmit)="withdraw(acc.id, withdrawForm)" #withdrawForm="ngForm" class="money-form">
                <mat-form-field appearance="outline" subscriptSizing="dynamic" class="money-field">
                  <mat-label>Valor do saque</mat-label>
                  <span matPrefix>R$&nbsp;</span>
                  <input matInput type="number" name="withdrawAmount" min="0.01" step="0.01"
                         [(ngModel)]="withdrawValue">
                </mat-form-field>
                <button mat-stroked-button type="submit">
                  <mat-icon>remove</mat-icon>
                  Sacar
                </button>
              </form>
            </div>
          </mat-card-content>
        </mat-card>
      } @else if (!error()) {
        <p class="muted">Carregando sua conta...</p>
      }
    </div>
  `,
})
export class AccountsPage implements OnInit {
  private readonly accountsService = inject(AccountsService);

  readonly account = signal<Account | null>(null);
  readonly error = signal('');
  readonly notice = signal('');
  depositValue: number | null = null;
  withdrawValue: number | null = null;

  ngOnInit(): void {
    this.accountsService.ensureAccount().subscribe({
      next: (account) => this.account.set(account),
      error: (e) => this.error.set(describeError(e)),
    });
  }

  deposit(accountId: number, form: NgForm): void {
    const amount = Number(this.depositValue);
    if (!this.validateAmount(amount)) {
      return;
    }
    this.clearMessages();
    this.accountsService.deposit(accountId, amount).subscribe({
      next: (account) => {
        form.resetForm();
        this.account.set(account);
        this.notice.set('Depósito realizado.');
      },
      error: (e) => this.error.set(describeError(e)),
    });
  }

  withdraw(accountId: number, form: NgForm): void {
    const amount = Number(this.withdrawValue);
    if (!this.validateAmount(amount)) {
      return;
    }
    this.clearMessages();
    this.accountsService.withdraw(accountId, amount).subscribe({
      next: (account) => {
        form.resetForm();
        this.account.set(account);
        this.notice.set('Saque realizado.');
      },
      // Saldo insuficiente chega como 422 ProblemDetail e aparece no banner.
      error: (e) => this.error.set(describeError(e)),
    });
  }

  private validateAmount(amount: number): boolean {
    if (!Number.isFinite(amount) || amount <= 0) {
      this.clearMessages();
      this.error.set('Informe um valor maior que zero.');
      return false;
    }
    return true;
  }

  private clearMessages(): void {
    this.error.set('');
    this.notice.set('');
  }
}
