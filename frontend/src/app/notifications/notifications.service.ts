import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { API_URLS } from '../core/config';
import { Notification } from './notification.model';

interface SseEvent {
  event: string;
  data: string;
}

@Injectable({ providedIn: 'root' })
export class NotificationsService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly baseUrl = `${API_URLS.notifications}/notifications`;

  list(): Observable<Notification[]> {
    return this.http.get<Notification[]>(this.baseUrl);
  }

  markRead(id: number): Observable<Notification> {
    return this.http.patch<Notification>(`${this.baseUrl}/${id}/read`, null);
  }

  /**
   * Escuta novas notificacoes por SSE usando fetch, porque o EventSource
   * nativo nao envia o header Authorization nos padroes atuais. Em caso de
   * queda, tenta reconectar com backoff e emite cada notificacao recebida.
   */
  stream(): Observable<Notification> {
    return new Observable<Notification>((subscriber) => {
      let closed = false;
      let controller: AbortController | null = null;
      let retryTimer: ReturnType<typeof setTimeout> | null = null;
      let retryDelay = 2000;

      const scheduleReconnect = () => {
        if (closed || retryTimer !== null) {
          return;
        }
        retryTimer = setTimeout(() => {
          retryTimer = null;
          void connect();
        }, retryDelay);
        retryDelay = Math.min(retryDelay * 2, 15000);
      };

      const connect = async () => {
        if (closed) {
          return;
        }
        controller = new AbortController();
        try {
          const token = this.auth.accessToken();
          const response = await fetch(`${this.baseUrl}/stream`, {
            method: 'GET',
            headers: {
              Authorization: `Bearer ${token}`,
              Accept: 'text/event-stream',
              'X-Correlation-Id': crypto.randomUUID(),
            },
            signal: controller.signal,
          });
          if (response.status === 401) {
            this.auth.handleUnauthorized();
          }
          if (!response.ok || !response.body) {
            throw new Error(`SSE request failed with status ${response.status}`);
          }
          retryDelay = 2000;
          const reader = response.body.getReader();
          const decoder = new TextDecoder();
          let buffer = '';

          while (!closed) {
            const { done, value } = await reader.read();
            if (done) {
              break;
            }
            buffer += decoder.decode(value, { stream: true });
            let separator = /\r?\n\r?\n/.exec(buffer);
            while (separator) {
              const block = buffer.slice(0, separator.index);
              buffer = buffer.slice(separator.index + separator[0].length);
              const event = parseSseBlock(block);
              if (event?.event === 'notification' && event.data) {
                try {
                  subscriber.next(JSON.parse(event.data) as Notification);
                } catch {
                  // Evento malformado e ignorado; a conexao continua.
                }
              }
              separator = /\r?\n\r?\n/.exec(buffer);
            }
          }
        } catch (error) {
          if (closed || (error instanceof DOMException && error.name === 'AbortError')) {
            return;
          }
        }
        if (!closed) {
          scheduleReconnect();
        }
      };

      void connect();

      return () => {
        closed = true;
        controller?.abort();
        if (retryTimer !== null) {
          clearTimeout(retryTimer);
        }
      };
    });
  }
}

function parseSseBlock(block: string): SseEvent | null {
  let event = 'message';
  const data: string[] = [];
  for (const rawLine of block.split(/\r?\n/)) {
    if (!rawLine || rawLine.startsWith(':')) {
      continue;
    }
    const separator = rawLine.indexOf(':');
    const field = separator === -1 ? rawLine : rawLine.slice(0, separator);
    let value = separator === -1 ? '' : rawLine.slice(separator + 1);
    if (value.startsWith(' ')) {
      value = value.slice(1);
    }
    if (field === 'event') {
      event = value;
    } else if (field === 'data') {
      data.push(value);
    }
  }
  return data.length > 0 ? { event, data: data.join('\n') } : null;
}
