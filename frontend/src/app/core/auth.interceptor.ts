import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { OAuthService } from 'angular-oauth2-oidc';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';
import { API_URLS } from './config';

function isApiRequest(url: string): boolean {
  return url.startsWith(API_URLS.accounts) || url.startsWith(API_URLS.notifications);
}

/**
 * Coloca o access token apenas nas chamadas as APIs do projeto e sincroniza
 * o estado de autenticacao caso a API responda 401.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const oauth = inject(OAuthService);
  const auth = inject(AuthService);
  const token = isApiRequest(req.url) ? oauth.getAccessToken() : '';

  const headers: Record<string, string> = { 'X-Correlation-Id': crypto.randomUUID() };
  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }
  const request = isApiRequest(req.url) ? req.clone({ setHeaders: headers }) : req;

  return next(request).pipe(
    catchError((err: unknown) => {
      if (err instanceof HttpErrorResponse && err.status === 401) {
        auth.handleUnauthorized();
      }
      return throwError(() => err);
    }),
  );
};
