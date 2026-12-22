import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { describeError } from '../core/problem-detail';
import { Notification } from './notification.model';
import { NotificationsService } from './notifications.service';

@Component({
  selector: 'app-notifications',
  imports: [CurrencyPipe, DatePipe],
  template: `
    <section class="card">
      <div class="row spread">
        <h2>Notificacoes</h2>
        <button type="button" (click)="load()">Atualizar</button>
      </div>

      @if (error()) { <p class="error">{{ error() }}</p> }

      @if (notifications().length === 0) {
        <p class="muted">Nenhuma transferencia concluida ainda.</p>
      } @else {
        <table>
          <thead>
            <tr><th>Id</th><th>Transferencia</th><th>De</th><th>Para</th><th>Valor</th><th>Quando</th></tr>
          </thead>
          <tbody>
            @for (n of notifications(); track n.id) {
              <tr>
                <td>{{ n.id }}</td>
                <td>{{ n.transferId }}</td>
                <td>{{ n.fromAccountId }}</td>
                <td>{{ n.toAccountId }}</td>
                <td>{{ n.amount | currency:'BRL' }}</td>
                <td>{{ n.occurredAt | date:'dd/MM/yyyy HH:mm:ss' }}</td>
              </tr>
            }
          </tbody>
        </table>
      }
    </section>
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
