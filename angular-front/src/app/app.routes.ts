import { Routes } from '@angular/router';
import { Accounts } from './accounts/accounts';
import { BotUi } from './bot-ui/bot-ui';
import { Credits } from './credits/credits';
import { Customers } from './customers/customers';
import { Login } from './login/login';
import { TelegramPage } from './telegram/telegram-page/telegram-page';
import { Unauthorized } from './unauthorized/unauthorized';
import { USER_ROLES } from './core/auth/auth.models';
import {
  authChildGuard,
  authGuard,
  guestGuard,
  homeRedirectGuard,
} from './core/guards/auth.guard';
import { roleChildGuard, roleGuard } from './core/guards/role.guard';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    canActivate: [homeRedirectGuard],
    component: Login,
  },
  {
    path: 'login',
    component: Login,
    canActivate: [guestGuard],
  },
  {
    path: 'unauthorized',
    component: Unauthorized,
  },
  {
    path: 'admin',
    canActivate: [authGuard, roleGuard],
    canActivateChild: [authChildGuard, roleChildGuard],
    data: { roles: [USER_ROLES.ADMIN] },
    children: [
      {
        path: '',
        pathMatch: 'full',
        redirectTo: 'customers',
      },
      {
        path: 'dashboard',
        loadComponent: () =>
          import('./advisor-dashboard/advisor-dashboard').then((m) => m.AdvisorDashboard),
      },
      {
        path: 'customers',
        component: Customers,
      },
      {
        path: 'accounts',
        component: Accounts,
      },
      {
        path: 'credits',
        component: Credits,
      },
      {
        path: 'botUi',
        component: BotUi,
      },
    ],
  },
  {
    path: 'client',
    canActivate: [authGuard, roleGuard],
    canActivateChild: [authChildGuard, roleChildGuard],
    data: { roles: [USER_ROLES.CLIENT] },
    children: [
      {
        path: '',
        pathMatch: 'full',
        redirectTo: 'accounts',
      },
      {
        path: 'accounts',
        component: Accounts,
      },
      {
        path: 'credits',
        component: Credits,
      },
      {
        path: 'telegram',
        component: TelegramPage,
      },
    ],
  },
  // Existing routes preserved and protected by AuthGuard & RoleGuard
  {
    path: 'dashboard',
    loadComponent: () =>
      import('./advisor-dashboard/advisor-dashboard').then((m) => m.AdvisorDashboard),
    canActivate: [authGuard, roleGuard],
    data: { roles: [USER_ROLES.ADMIN] },
  },
  {
    path: 'customers',
    component: Customers,
    canActivate: [authGuard, roleGuard],
    data: { roles: [USER_ROLES.ADMIN] },
  },
  {
    path: 'accounts',
    component: Accounts,
    canActivate: [authGuard, roleGuard],
    data: { roles: [USER_ROLES.CLIENT, USER_ROLES.ADMIN] },
  },
  {
    path: 'credits',
    component: Credits,
    canActivate: [authGuard, roleGuard],
    data: { roles: [USER_ROLES.CLIENT, USER_ROLES.ADMIN] },
  },
  {
    path: 'botUi',
    component: BotUi,
    canActivate: [authGuard, roleGuard],
    data: { roles: [USER_ROLES.ADMIN] },
  },
  {
    path: '**',
    redirectTo: '',
  },
];
