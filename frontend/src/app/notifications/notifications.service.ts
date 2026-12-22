import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_URLS } from '../core/config';
import { Notification } from './notification.model';

@Injectable({ providedIn: 'root' })
export class NotificationsService {
  private readonly http = inject(HttpClient);

  list(): Observable<Notification[]> {
    return this.http.get<Notification[]>(`${API_URLS.notifications}/notifications`);
  }
}
