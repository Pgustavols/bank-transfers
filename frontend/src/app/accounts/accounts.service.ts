import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_URLS } from '../core/config';
import { Account, AccountLookupResult, AccountMovement } from './account.model';

@Injectable({ providedIn: 'root' })
export class AccountsService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${API_URLS.accounts}/accounts`;

  /**
   * Abre (ou devolve) a conta unica do usuario logado. O backend cria a conta
   * com o nome do Keycloak na primeira chamada e devolve a mesma nas seguintes.
   */
  ensureAccount(): Observable<Account> {
    return this.http.post<Account>(`${this.baseUrl}/me`, null);
  }

  /**
   * Busca pontual de destinatario por e-mail ou username. Devolve so id e
   * titular; 404 quando a chave nao existe e 422 para a propria conta.
   */
  lookup(key: string): Observable<AccountLookupResult> {
    return this.http.get<AccountLookupResult>(`${this.baseUrl}/lookup`, {
      params: { key },
    });
  }

  /** Movimentacoes recentes da conta do usuario logado. */
  movements(id: number): Observable<AccountMovement[]> {
    return this.http.get<AccountMovement[]>(`${this.baseUrl}/${id}/movements`);
  }

  deposit(id: number, amount: number, idempotencyKey: string = crypto.randomUUID()): Observable<Account> {
    // Idempotency-Key unica por operacao: se a requisicao for repetida, a API
    // devolve o resultado original em vez de depositar duas vezes.
    return this.http.post<Account>(`${this.baseUrl}/${id}/deposits`, { amount }, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
  }

  withdraw(id: number, amount: number, idempotencyKey: string = crypto.randomUUID()): Observable<Account> {
    return this.http.post<Account>(`${this.baseUrl}/${id}/withdrawals`, { amount }, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
  }
}
