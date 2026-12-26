import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { Customer } from '../models/customer-model';
import { CustomersService } from '../services/customers/customers';

@Component({
  imports: [],
  selector: 'app-customers',
  styleUrl: './customers.css',
  templateUrl: './customers.html',
})
export class Customers implements OnInit {
  private customerService = inject(CustomersService);

  customers = signal<Customer[]>([]);
  searchTerm = signal<string>('');
  isLoading = signal<boolean>(true);
  errorMessage = signal<string | null>(null);

  filteredCustomers = computed(() => {
    const query = this.searchTerm().trim().toLowerCase();
    if (!query) {
      return this.customers();
    }
    return this.customers().filter(
      (customer) =>
        customer.name.toLowerCase().includes(query) ||
        customer.email.toLowerCase().includes(query) ||
        String(customer.id).includes(query)
    );
  });

  uniqueDomainsCount = computed(() => {
    const domains = new Set(
      this.customers()
        .map((c) => c.email.split('@')[1]?.toLowerCase())
        .filter((domain): domain is string => Boolean(domain))
    );
    return domains.size;
  });

  ngOnInit(): void {
    this.loadCustomers();
  }

  loadCustomers(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);

    this.customerService.getAllCustomers().subscribe({
      next: (data) => {
        this.customers.set(data);
        this.isLoading.set(false);
      },
      error: (error) => {
        console.error(error);
        this.errorMessage.set('Failed to load customers. Please verify the service is running and try again.');
        this.isLoading.set(false);
      },
    });
  }

  onSearch(event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.searchTerm.set(value);
  }

  clearSearch(): void {
    this.searchTerm.set('');
  }

  getInitials(name: string): string {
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
