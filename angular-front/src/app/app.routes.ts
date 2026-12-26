import { Routes } from '@angular/router';
import { Accounts } from './accounts/accounts';
import { BotUi } from './bot-ui/bot-ui';
import { Credits } from './credits/credits';
import { Customers } from './customers/customers';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    redirectTo: 'customers'
  },
  {
    path: 'customers',
    component: Customers
  },
  {
    path: 'accounts',
    component: Accounts
  },
  {
    path: 'credits',
    component: Credits
  },
  {
    path: 'botUi',
    component: BotUi
  },
  {
    path: '**',
    redirectTo: 'customers'
  }
];
