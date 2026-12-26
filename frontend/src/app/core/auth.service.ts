import { Injectable, inject, signal } from '@angular/core';
import { OAuthService } from 'angular-oauth2-oidc';
import { filter } from 'rxjs';
import { authConfig } from './config';

/**
 * Encapsula o angular-oauth2-oidc. O componente nunca fala com a lib direto:
 * so pergunta se esta logado, quem e o usuario, e chama login/logout.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly oauth = inject(OAuthService);

  readonly loggedIn = signal(false);
  readonly userName = signal('');

  constructor() {
    this.oauth.configure(authConfig);
    // O estado muda quando o token chega, expira, o discovery carrega ou o usuario sai.
    this.oauth.events
      .pipe(
        filter((e) =>
          [
            'token_received',
            'token_expires',
            'token_refresh_error',
            'session_terminated',
            'session_error',
            'logout',
            'discovery_document_loaded',
          ].includes(e.type),
        ),
      )
      .subscribe(() => this.refreshState());
  }

  /**
   * Chamado no bootstrap da aplicacao: carrega o discovery do Keycloak e,
   * se a URL tem o ?code do retorno do login, troca o code por token.
   */
  init(): Promise<boolean> {
    return this.oauth
      .loadDiscoveryDocumentAndTryLogin()
      .then(() => {
        // Com responseType 'code' a lib renova o token com refresh_token
        // quando ele esta perto de expirar (sem iframe).
        this.oauth.setupAutomaticSilentRefresh();
        this.refreshState();
        return true;
      })
      .catch(() => {
        // Nao trava o bootstrap do Angular caso o Keycloak esteja indisponivel.
        this.refreshState();
        return false;
      });
  }

  handleUnauthorized(): void {
    this.refreshState();
  }

  login(): void {
    this.oauth.initCodeFlow();
  }

  logout(): void {
    this.oauth.logOut();
  }

  accessToken(): string {
    return this.oauth.getAccessToken();
  }

  private refreshState(): void {
    const claims = this.oauth.getIdentityClaims() as { preferred_username?: string } | null;
    this.userName.set(claims?.preferred_username ?? '');
    this.loggedIn.set(this.oauth.hasValidAccessToken());
  }
}
