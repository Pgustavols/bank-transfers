import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_URLS } from '../core/config';
import { Account } from './account.model';

@Injectable({ providedIn: 'root' })
export class AccountsService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${API_URLS.accounts}/accounts`;

  list(): Observable<Account[]> {
    return this.http.get<Account[]>(this.baseUrl);
  }

  create(holderName: string): Observable<Account> {
    return this.http.post<Account>(this.baseUrl, { holderName });
  }

  deposit(id: number, amount: number): Observable<Account> {
    // Idempotency-Key unica por operacao: se a requisicao for repetida, a API
    // devolve o resultado original em vez de depositar duas vezes.
    return this.http.post<Account>(`${this.baseUrl}/${id}/deposits`, { amount }, {
      headers: { 'Idempotency-Key': crypto.randomUUID() },
    });
  }
}
