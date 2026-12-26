import { Component, computed, HostListener, inject, OnInit, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { CreditsService } from '../services/credit/credits-service';
import { CustomersService } from '../services/customers/customers';
import {
  CreditRequestModel,
  CreditRequestResponseModel,
  CreditStatus,
} from '../models/credit-model';


type CreditStatusFilter = 'ALL' | CreditStatus;

@Component({
  imports: [ReactiveFormsModule, DecimalPipe, DatePipe],
  selector: 'app-credits',
  styleUrl: './credits.css',
  templateUrl: './credits.html',
})
export class Credits implements OnInit {
  private readonly creditsService = inject(CreditsService);
  private readonly customersService = inject(CustomersService);
  private readonly fb = inject(FormBuilder);

  readonly CreditStatus = CreditStatus;

  credits = signal<CreditRequestResponseModel[]>([]);
  isLoading = signal<boolean>(true);
  errorMessage = signal<string | null>(null);
  successMessage = signal<string | null>(null);

  searchTerm = signal<string>('');
  selectedStatus = signal<CreditStatusFilter>('ALL');

  processingId = signal<number | string | null>(null);
  processingAction = signal<'accept' | 'reject' | null>(null);

  isModalOpen = signal<boolean>(false);
  isSubmitting = signal<boolean>(false);
  formErrorMessage = signal<string | null>(null);

  creditForm = this.fb.group({
    clientId: ['', [Validators.required]],
    amount: [null as number | null, [Validators.required, Validators.min(1)]],
    duration: [12 as number | null, [Validators.required, Validators.min(1), Validators.pattern(/^\d+$/)]],
    reason: ['', [Validators.required, Validators.minLength(3)]],
  });

  totalRequestedAmount = computed(() =>
    this.credits().reduce((sum, credit) => sum + (Number(credit.amount) || 0), 0)
  );

  pendingCount = computed(
    () => this.credits().filter((c) => this.normalizeStatus(c.status) === CreditStatus.PENDING).length
  );

  acceptedCount = computed(
    () => this.credits().filter((c) => this.normalizeStatus(c.status) === CreditStatus.ACCEPTED).length
  );

  rejectedCount = computed(
    () => this.credits().filter((c) => this.normalizeStatus(c.status) === CreditStatus.REJECTED).length
  );

  filteredCredits = computed(() => {
    const query = this.searchTerm().trim().toLowerCase();
    const statusFilter = this.selectedStatus();

    return this.credits().filter((credit) => {
      const normalized = this.normalizeStatus(credit.status);
      if (statusFilter !== 'ALL' && normalized !== statusFilter) {
        return false;
      }
      if (!query) {
        return true;
      }
      return (
        String(credit.id).toLowerCase().includes(query) ||
        String(credit.customerId ?? '').toLowerCase().includes(query) ||
        (credit.reasonOfCustomer ?? '').toLowerCase().includes(query) ||
        String(credit.status ?? '').toLowerCase().includes(query)
      );
    });
  });

  ngOnInit(): void {
    this.loadCredits();
  }

  @HostListener('document:keydown.escape')
  onEscapeKey(): void {
    if (this.isModalOpen() && !this.isSubmitting()) {
      this.closeModal();
    }
  }

  loadCredits(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);

    this.creditsService.getAllCredits().subscribe({
      next: (data) => {
        this.credits.set(data ?? []);
        this.isLoading.set(false);
      },
      error: (err) => {
        console.error('Failed to load credits:', err);
        this.errorMessage.set(
          'Failed to load credits. Please verify credit-service is running and check the endpoint URL in CreditsService.'
        );
        this.isLoading.set(false);
      },
    });
  }


  openModal(): void {
    this.formErrorMessage.set(null);
    this.creditForm.reset({
      clientId: '',
      amount: null,
      duration: 12,
      reason: '',
    });
    this.isModalOpen.set(true);
  }

  closeModal(): void {
    if (this.isSubmitting()) return;
    this.isModalOpen.set(false);
    this.formErrorMessage.set(null);
  }

  submitCredit(): void {
    if (this.creditForm.invalid) {
      this.creditForm.markAllAsTouched();
      return;
    }

    const raw = this.creditForm.getRawValue();
    const payload: CreditRequestModel = {
      amount: Number(raw.amount),
      duration: Math.trunc(Number(raw.duration)),
      clientId: String(raw.clientId ?? '').trim(),
      reason: String(raw.reason ?? '').trim(),
    };

    this.isSubmitting.set(true);
    this.formErrorMessage.set(null);

    this.creditsService.createCredit(payload).subscribe({
      next: (created) => {
        this.isSubmitting.set(false);
        this.isModalOpen.set(false);
        if (created && created.id !== undefined && created.id !== null) {
          this.credits.update((list) => [created, ...list]);
        } else {
          this.loadCredits();
        }
        this.showSuccess('Credit request submitted successfully.');
      },
      error: (err) => {
        console.error('Failed to create credit:', err);
        this.formErrorMessage.set(
          'Could not submit the credit request. Please verify the service is running and try again.'
        );
        this.isSubmitting.set(false);
      },
    });
  }

  acceptCredit(credit: CreditRequestResponseModel): void {
    if (this.processingId() !== null) return;

    this.processingId.set(credit.id);
    this.processingAction.set('accept');
    this.errorMessage.set(null);

    this.creditsService.acceptCredit(credit.id).subscribe({
      next: (updated) => {
        this.credits.update((list) =>
          list.map((item) =>
            item.id === credit.id
              ? updated && updated.status
                ? updated
                : { ...item, status: CreditStatus.ACCEPTED }
              : item
          )
        );
        this.processingId.set(null);
        this.processingAction.set(null);
        this.showSuccess(`Credit #${credit.id} has been accepted.`);
      },
      error: (err) => {
        console.error('Failed to accept credit:', err);
        this.errorMessage.set(`Failed to accept credit #${credit.id}. Please try again.`);
        this.processingId.set(null);
        this.processingAction.set(null);
      },
    });
  }

  rejectCredit(credit: CreditRequestResponseModel): void {
    if (this.processingId() !== null) return;

    this.processingId.set(credit.id);
    this.processingAction.set('reject');
    this.errorMessage.set(null);

    this.creditsService.rejectCredit(credit.id).subscribe({
      next: (updated) => {
        this.credits.update((list) =>
          list.map((item) =>
            item.id === credit.id
              ? updated && updated.status
                ? updated
                : { ...item, status: CreditStatus.REJECTED }
              : item
          )
        );
        this.processingId.set(null);
        this.processingAction.set(null);
        this.showSuccess(`Credit #${credit.id} has been rejected.`);
      },
      error: (err) => {
        console.error('Failed to reject credit:', err);
        this.errorMessage.set(`Failed to reject credit #${credit.id}. Please try again.`);
        this.processingId.set(null);
        this.processingAction.set(null);
      },
    });
  }

  onSearch(event: Event): void {
    this.searchTerm.set((event.target as HTMLInputElement).value);
  }

  setStatusFilter(status: CreditStatusFilter): void {
    this.selectedStatus.set(status);
  }

  clearFilters(): void {
    this.searchTerm.set('');
    this.selectedStatus.set('ALL');
  }

  dismissSuccess(): void {
    this.successMessage.set(null);
  }

  normalizeStatus(status: string | CreditStatus | undefined): CreditStatus {
    const value = String(status ?? 'PENDING').toUpperCase();
    if (value === 'ACCEPTED' || value === 'APPROVED') {
      return CreditStatus.ACCEPTED;
    }
    if (value === 'REJECTED' || value === 'REFUSED' || value === 'DECLINED') {
      return CreditStatus.REJECTED;
    }
    return CreditStatus.PENDING;
  }

  formatStatus(status: string | CreditStatus | undefined): string {
    const normalized = this.normalizeStatus(status);
    switch (normalized) {
      case CreditStatus.ACCEPTED:
        return 'Accepted';
      case CreditStatus.REJECTED:
        return 'Rejected';
      default:
        return 'Pending';
    }
  }

  isAccepted(status: string | CreditStatus | undefined): boolean {
    return this.normalizeStatus(status) === CreditStatus.ACCEPTED;
  }

  isRejected(status: string | CreditStatus | undefined): boolean {
    return this.normalizeStatus(status) === CreditStatus.REJECTED;
  }

  isProcessing(id: number | string, action?: 'accept' | 'reject'): boolean {
    if (this.processingId() !== id) return false;
    return action ? this.processingAction() === action : true;
  }

  isFieldInvalid(fieldName: 'clientId' | 'amount' | 'duration' | 'reason'): boolean {
    const control = this.creditForm.controls[fieldName];
    return control.invalid && (control.dirty || control.touched);
  }

  private showSuccess(message: string): void {
    this.successMessage.set(message);
  }
}
