import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { OAuthService } from 'angular-oauth2-oidc';

/**
 * Coloca o access token em toda chamada HTTP. As APIs sao resource servers:
 * sem Authorization: Bearer o account-service devolve 401.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const token = inject(OAuthService).getAccessToken();
  if (!token) {
    return next(req);
  }
  return next(req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }));
};
