import { inject } from '@angular/core';
import { CanActivateFn } from '@angular/router';
import { AuthService } from './auth.service';

/**
 * Bloqueia as rotas internas sem token. O bootstrap ja carregou o discovery
 * e tentou o login, entao loggedIn() reflete o estado real quando o guard roda.
 */
export const authGuard: CanActivateFn = () => inject(AuthService).loggedIn();
