import { Routes } from '@angular/router';
import { authGuard } from './core/auth.guard';

export const routes: Routes = [
  {
    path: '',
    canActivate: [authGuard],
    loadComponent: () => import('./accounts/accounts.page').then((m) => m.AccountsPage),
  },
  {
    path: 'transfer',
    canActivate: [authGuard],
    loadComponent: () => import('./transfers/transfer.page').then((m) => m.TransferPage),
  },
  {
    path: 'notifications',
    canActivate: [authGuard],
    loadComponent: () => import('./notifications/notifications.page').then((m) => m.NotificationsPage),
  },
  { path: '**', redirectTo: '' },
];
