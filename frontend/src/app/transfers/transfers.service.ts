import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_URLS } from '../core/config';
import { TransferResponse } from './transfer.model';

@Injectable({ providedIn: 'root' })
export class TransfersService {
  private readonly http = inject(HttpClient);

  transfer(
    fromAccountId: number,
    toAccountId: number,
    amount: number,
    idempotencyKey: string = crypto.randomUUID(),
  ): Observable<TransferResponse> {
    return this.http.post<TransferResponse>(`${API_URLS.accounts}/transfers`,
      { fromAccountId, toAccountId, amount },
      { headers: { 'Idempotency-Key': idempotencyKey } });
  }
}
