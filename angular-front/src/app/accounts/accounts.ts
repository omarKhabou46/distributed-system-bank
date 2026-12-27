import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { AccountsService } from '../services/account/accounts-service';
import { AccountsResponseModel, AccountType } from '../models/accounts-model';
import { AuthService } from '../core/auth/auth.service';
import { TelegramLinkCard } from '../telegram/telegram-link-card/telegram-link-card';

type AccountTypeFilter = 'ALL' | AccountType;

@Component({
  imports: [DatePipe, DecimalPipe, TelegramLinkCard],
  selector: 'app-accounts',
  styleUrl: './accounts.css',
  templateUrl: './accounts.html',
})
export class Accounts implements OnInit {
  private readonly accountService = inject(AccountsService);
  private readonly authService = inject(AuthService);

  readonly AccountType = AccountType;
  readonly isClient = this.authService.isClient;
  readonly isAdmin = this.authService.isAdmin;

  accounts = signal<AccountsResponseModel[]>([]);
  isLoading = signal<boolean>(true);
  errorMessage = signal<string | null>(null);
  searchTerm = signal<string>('');
  selectedType = signal<AccountTypeFilter>('ALL');

  totalBalance = computed(() =>
    this.accounts().reduce((sum, account) => sum + (account.balance ?? 0), 0)
  );

  currentAccountsCount = computed(
    () => this.accounts().filter((a) => a.type === AccountType.CURRENT_ACCOUNT).length
  );

  savingAccountsCount = computed(
    () => this.accounts().filter((a) => a.type === AccountType.SAVING_ACCOUNT).length
  );

  filteredAccounts = computed(() => {
    const query = this.searchTerm().trim().toLowerCase();
    const typeFilter = this.selectedType();

    return this.accounts().filter((account) => {
      const matchesType = typeFilter === 'ALL' || account.type === typeFilter;
      if (!matchesType) {
        return false;
      }
      if (!query) {
        return true;
      }
      return (
        String(account.id).includes(query) ||
        String(account.customerId).includes(query) ||
        (account.customerName ?? '').toLowerCase().includes(query) ||
        account.type.toLowerCase().includes(query)
      );
    });
  });

  ngOnInit(): void {
    this.loadAccounts();
  }

  loadAccounts(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);

    this.accountService.getAllAccounts().subscribe({
      next: (result) => {
        this.accounts.set(result);
        this.isLoading.set(false);
      },
      error: (err) => {
        console.error(err);
        this.errorMessage.set(
          'Failed to load bank accounts. Please verify the service is running and try again.'
        );
        this.isLoading.set(false);
      },
    });
  }

  onSearch(event: Event): void {
    this.searchTerm.set((event.target as HTMLInputElement).value);
  }

  clearFilters(): void {
    this.searchTerm.set('');
    this.selectedType.set('ALL');
  }

  setTypeFilter(type: AccountTypeFilter): void {
    this.selectedType.set(type);
  }

  isSavingAccount(type: AccountType): boolean {
    return type === AccountType.SAVING_ACCOUNT;
  }

  formatAccountType(type: AccountType): string {
    return type === AccountType.SAVING_ACCOUNT ? 'Saving' : 'Current';
  }

  getInitials(name: string): string {
    if (!name) return '?';
    const parts = name.trim().split(/\s+/);
    if (parts.length >= 2) {
      return (parts[0][0] + parts[1][0]).toUpperCase();
    }
    return name.slice(0, 2).toUpperCase();
  }

  getAvatarTone(id: number): string {
    return `avatar-tone-${Math.abs(id) % 5}`;
  }
}
