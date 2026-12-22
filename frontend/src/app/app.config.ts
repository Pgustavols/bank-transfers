import { registerLocaleData } from '@angular/common';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import localePt from '@angular/common/locales/pt';
import { ApplicationConfig, LOCALE_ID, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter } from '@angular/router';
import { provideOAuthClient } from 'angular-oauth2-oidc';
import { routes } from './app.routes';
import { authInterceptor } from './core/auth.interceptor';
import { AuthService } from './core/auth.service';

// Valores em pt-BR: o currency pipe mostra "R$ 150,00" em vez de "R$150.00".
registerLocaleData(localePt);

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes),
    provideHttpClient(withInterceptors([authInterceptor])),
    provideOAuthClient(),
    { provide: LOCALE_ID, useValue: 'pt-BR' },
    // Antes da primeira rota: carrega o discovery do Keycloak e troca o
    // ?code do login por token. Sem isso o guard veria o usuario deslogado.
    provideAppInitializer(() => inject(AuthService).init()),
  ],
};
