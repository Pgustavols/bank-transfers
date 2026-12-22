import { CurrencyPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Account, AccountDirectoryEntry } from '../accounts/account.model';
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
      <p class="page-subtitle">
        A conta de origem é a sua. Escolha uma conta de destino cadastrada por outro usuário.
      </p>

      @if (error()) {
        <div class="banner error"><mat-icon>error</mat-icon><span>{{ error() }}</span></div>
      }
      @if (result(); as transfer) {
        <div class="banner notice">
          <mat-icon>check_circle</mat-icon>
          <span>
            Transferência {{ transfer.id }} de {{ transfer.amount | currency:'BRL' }}
            para a conta {{ transfer.toAccountId }} concluída.
          </span>
        </div>
      }

      @if (ownAccount(); as from) {
        <mat-card appearance="outlined" class="form-card">
          <mat-card-content>
            <div class="from-account">
              <div class="notif-icon"><mat-icon>account_balance</mat-icon></div>
              <div class="notif-body">
                <strong>De: {{ from.holderName }}</strong>
                <span>Conta #{{ from.id }} — saldo {{ from.balance | currency:'BRL' }}</span>
              </div>
            </div>

            <form (ngSubmit)="submit(transferForm)" #transferForm="ngForm" class="transfer-form">
              <mat-form-field appearance="outline">
                <mat-label>Conta de destino</mat-label>
                <mat-icon matPrefix>person</mat-icon>
                <mat-select name="toAccountId" [(ngModel)]="toAccountId" required>
                  @for (destination of destinations(); track destination.id) {
                    <mat-option [value]="destination.id">
                      #{{ destination.id }} - {{ destination.holderName }}
                    </mat-option>
                  }
                </mat-select>
              </mat-form-field>

              @if (destinations().length === 0) {
                <p class="muted">
                  Nenhuma outra conta cadastrada. Peça para outra pessoa entrar no sistema
                  uma vez: a conta dela é criada automaticamente.
                </p>
              }

              <mat-form-field appearance="outline">
                <mat-label>Valor</mat-label>
                <span matPrefix>R$&nbsp;</span>
                <input matInput type="number" name="amount" [(ngModel)]="amount"
                       min="0.01" step="0.01" required>
              </mat-form-field>

              <button mat-flat-button type="submit" [disabled]="destinations().length === 0">
                <mat-icon>swap_horiz</mat-icon>
                Transferir
              </button>
            </form>
          </mat-card-content>
        </mat-card>
      } @else if (!error()) {
        <p class="muted">Carregando sua conta...</p>
      }
    </div>
  `,
})
export class TransferPage implements OnInit {
  private readonly accountsService = inject(AccountsService);
  private readonly transfersService = inject(TransfersService);

  readonly ownAccount = signal<Account | null>(null);
  readonly destinations = signal<AccountDirectoryEntry[]>([]);
  readonly error = signal('');
  readonly result = signal<TransferResponse | null>(null);
  toAccountId: number | null = null;
  amount: number | null = null;

  ngOnInit(): void {
    this.accountsService.ensureAccount().subscribe({
      next: (account) => {
        this.ownAccount.set(account);
        this.loadDestinations();
      },
      error: (e) => this.error.set(describeError(e)),
    });
  }

  submit(form: NgForm): void {
    this.error.set('');
    this.result.set(null);

    const from = this.ownAccount();
    if (!from) {
      this.error.set('Sua conta ainda não foi carregada.');
      return;
    }
    if (this.toAccountId === null) {
      this.error.set('Selecione a conta de destino.');
      return;
    }
    const amount = Number(this.amount);
    if (!Number.isFinite(amount) || amount <= 0) {
      this.error.set('Informe um valor maior que zero.');
      return;
    }

    this.transfersService.transfer(from.id, this.toAccountId, amount).subscribe({
      next: (transfer) => {
        this.result.set(transfer);
        form.resetForm();
        // Recarrega a conta para mostrar o saldo depois do debito.
        this.accountsService.ensureAccount().subscribe({
          next: (account) => this.ownAccount.set(account),
          error: (e) => this.error.set(describeError(e)),
        });
      },
      // Erros de negocio (saldo insuficiente, conta inexistente, validacao)
      // chegam como ProblemDetail e sao mostrados aqui.
      error: (e) => this.error.set(describeError(e)),
    });
  }

  private loadDestinations(): void {
    this.accountsService.directory().subscribe({
      next: (destinations) => this.destinations.set(destinations),
      error: (e) => this.error.set(describeError(e)),
    });
  }
}
