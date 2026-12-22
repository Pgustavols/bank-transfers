import { CurrencyPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { describeError } from '../core/problem-detail';
import { Account } from './account.model';
import { AccountsService } from './accounts.service';

@Component({
  selector: 'app-accounts',
  imports: [FormsModule, CurrencyPipe],
  template: `
    <section class="card">
      <h2>Contas</h2>

      @if (error()) { <p class="error">{{ error() }}</p> }
      @if (notice()) { <p class="notice">{{ notice() }}</p> }

      <form (ngSubmit)="create()" class="row">
        <input name="holderName" [(ngModel)]="holderName" maxlength="100"
               placeholder="Nome do titular" required>
        <button type="submit">Criar conta</button>
      </form>

      @if (accounts().length === 0) {
        <p class="muted">Nenhuma conta ainda. Crie a primeira acima.</p>
      } @else {
        <table>
          <thead>
            <tr><th>Id</th><th>Titular</th><th>Saldo</th><th>Depositar</th></tr>
          </thead>
          <tbody>
            @for (account of accounts(); track account.id) {
              <tr>
                <td>{{ account.id }}</td>
                <td>{{ account.holderName }}</td>
                <td>{{ account.balance | currency:'BRL' }}</td>
                <td class="row">
                  <input type="number" min="0.01" step="0.01"
                         [name]="'deposit-' + account.id"
                         [(ngModel)]="depositValues[account.id]" placeholder="0,00">
                  <button type="button" (click)="deposit(account.id)">Depositar</button>
                </td>
              </tr>
            }
          </tbody>
        </table>
      }
    </section>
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

  create(): void {
    this.clearMessages();
    const holderName = this.holderName.trim();
    if (!holderName) {
      this.error.set('Informe o nome do titular.');
      return;
    }
    this.accountsService.create(holderName).subscribe({
      next: () => {
        this.holderName = '';
        this.notice.set('Conta criada.');
        this.load();
      },
      error: (e) => this.error.set(describeError(e)),
    });
  }

  deposit(accountId: number): void {
    this.clearMessages();
    const amount = Number(this.depositValues[accountId]);
    if (!Number.isFinite(amount) || amount <= 0) {
      this.error.set('Informe um valor de deposito maior que zero.');
      return;
    }
    this.accountsService.deposit(accountId, amount).subscribe({
      next: (account) => {
        this.depositValues[accountId] = 0;
        this.notice.set(`Deposito de ${amount} aplicado na conta ${account.id}.`);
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
