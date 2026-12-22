import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { describeError } from '../core/problem-detail';
import { Notification } from './notification.model';
import { NotificationsService } from './notifications.service';

@Component({
  selector: 'app-notifications',
  imports: [CurrencyPipe, DatePipe, MatCardModule, MatIconModule, MatButtonModule],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h2 class="page-title">Notificações</h2>
          <p class="page-subtitle">Transferências concluídas, recebidas via Kafka.</p>
        </div>
        <button mat-stroked-button type="button" (click)="load()">
          <mat-icon>refresh</mat-icon>
          Atualizar
        </button>
      </div>

      @if (error()) {
        <div class="banner error"><mat-icon>error</mat-icon><span>{{ error() }}</span></div>
      }

      @if (notifications().length === 0) {
        <div class="empty">
          <mat-icon>notifications_none</mat-icon>
          <p>Nenhuma transferência concluída ainda.</p>
        </div>
      } @else {
        <mat-card appearance="outlined" class="form-card">
          <mat-card-content>
            @for (n of notifications(); track n.id) {
              <div class="notification-item">
                <div class="notif-icon"><mat-icon>swap_horiz</mat-icon></div>
                <div class="notif-body">
                  <strong>Transferência #{{ n.transferId }} - {{ n.amount | currency:'BRL' }}</strong>
                  <span>Conta {{ n.fromAccountId }} para conta {{ n.toAccountId }}</span>
                </div>
                <span class="muted">{{ n.occurredAt | date:'dd/MM/yyyy HH:mm:ss' }}</span>
              </div>
            }
          </mat-card-content>
        </mat-card>
      }
    </div>
  `,
})
export class NotificationsPage implements OnInit {
  private readonly notificationsService = inject(NotificationsService);

  readonly notifications = signal<Notification[]>([]);
  readonly error = signal('');

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.error.set('');
    this.notificationsService.list().subscribe({
      next: (notifications) => this.notifications.set(notifications),
      error: (e) => this.error.set(describeError(e)),
    });
  }
}
