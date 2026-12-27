import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_URLS } from '../core/config';
import { Account, AccountLookupResult, MovementPage, MovementQuery, Reconciliation } from './account.model';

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

  /** Extrato paginado da conta do usuario logado, com filtros opcionais. */
  movements(id: number, query: MovementQuery = {}): Observable<MovementPage> {
    let params = new HttpParams()
      .set('page', query.page ?? 0)
      .set('size', query.size ?? 10);
    if (query.type) {
      params = params.set('type', query.type);
    }
    if (query.from) {
      params = params.set('from', query.from);
    }
    if (query.to) {
      params = params.set('to', query.to);
    }
    return this.http.get<MovementPage>(`${this.baseUrl}/${id}/movements`, { params });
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

  /** Congela a conta: saques e transferencias enviadas passam a ser recusados. */
  freeze(id: number): Observable<Account> {
    return this.http.post<Account>(`${this.baseUrl}/${id}/freeze`, null);
  }

  /** Reativa a conta congelada, liberando as saidas novamente. */
  activate(id: number): Observable<Account> {
    return this.http.post<Account>(`${this.baseUrl}/${id}/activate`, null);
  }

  /** Confere o saldo materializado da conta contra a soma dos lancamentos do ledger. */
  reconciliation(id: number): Observable<Reconciliation> {
    return this.http.get<Reconciliation>(`${this.baseUrl}/${id}/reconciliation`);
  }
}
