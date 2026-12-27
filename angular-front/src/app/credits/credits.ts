import { Component, computed, HostListener, inject, OnInit, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { CreditsService } from '../services/credit/credits-service';
import { AuthService } from '../core/auth/auth.service';
import {
  CreditChannel,
  CreditDecisionRequestModel,
  CreditRequestModel,
  CreditResponseModel,
  CreditStatus,
} from '../models/credit-model';
import { normalizeCreditChannel, normalizeCreditStatus } from './credit-metrics.utils';

type CreditStatusFilter = 'ALL' | CreditStatus;
type DecisionAction = 'accept' | 'reject';

@Component({
  imports: [ReactiveFormsModule, DecimalPipe, DatePipe, RouterLink],
  selector: 'app-credits',
  styleUrl: './credits.css',
  templateUrl: './credits.html',
})
export class Credits implements OnInit {
  private readonly creditsService = inject(CreditsService);
  private readonly authService = inject(AuthService);
  private readonly fb = inject(FormBuilder);

  readonly CreditStatus = CreditStatus;
  readonly CreditChannel = CreditChannel;
  readonly isAdmin = this.authService.isAdmin;
  readonly isClient = this.authService.isClient;

  credits = signal<CreditResponseModel[]>([]);
  isLoading = signal<boolean>(true);
  errorMessage = signal<string | null>(null);
  successMessage = signal<string | null>(null);

  searchTerm = signal<string>('');
  selectedStatus = signal<CreditStatusFilter>('ALL');

  // New credit modal state
  isModalOpen = signal<boolean>(false);
  isSubmitting = signal<boolean>(false);
  formErrorMessage = signal<string | null>(null);

  // Accept / Reject decision modal state
  decisionCredit = signal<CreditResponseModel | null>(null);
  decisionAction = signal<DecisionAction | null>(null);
  isSubmittingDecision = signal<boolean>(false);
  decisionErrorMessage = signal<string | null>(null);

  creditForm = this.fb.group({
    amount: [null as number | null, [Validators.required, Validators.min(1)]],
    duration: [
      12 as number | null,
      [Validators.required, Validators.min(1), Validators.pattern(/^\d+$/)],
    ],
    reason: ['', [Validators.required, Validators.minLength(3)]],
  });

  decisionForm = this.fb.group({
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
        (credit.reference ?? '').toLowerCase().includes(query) ||
        (credit.customerEmail ?? '').toLowerCase().includes(query) ||
        (credit.reasonOfCustomer ?? credit.reason ?? '').toLowerCase().includes(query) ||
        (credit.reasonOfBank ?? '').toLowerCase().includes(query) ||
        String(credit.channel ?? '').toLowerCase().includes(query) ||
        String(credit.status ?? '').toLowerCase().includes(query)
      );
    });
  });

  ngOnInit(): void {
    this.loadCredits();
  }

  @HostListener('document:keydown.escape')
  onEscapeKey(): void {
    if (this.decisionCredit() && !this.isSubmittingDecision()) {
      this.closeDecisionModal();
      return;
    }
    if (this.isModalOpen() && !this.isSubmitting()) {
      this.closeModal();
    }
  }

  loadCredits(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);

    const request$ = this.isAdmin()
      ? this.creditsService.getAllCredits()
      : this.creditsService.getMyCredits();

    request$.subscribe({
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
        const refLabel = created?.reference ? ` Reference: ${created.reference}` : '';
        this.showSuccess(`Credit request submitted successfully.${refLabel}`);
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

  openDecisionModal(credit: CreditResponseModel, action: DecisionAction): void {
    if (!this.isPending(credit.status)) {
      return;
    }
    this.decisionCredit.set(credit);
    this.decisionAction.set(action);
    this.decisionErrorMessage.set(null);
    this.decisionForm.reset({ reason: '' });
  }

  closeDecisionModal(): void {
    if (this.isSubmittingDecision()) return;
    this.decisionCredit.set(null);
    this.decisionAction.set(null);
    this.decisionErrorMessage.set(null);
  }

  confirmDecision(): void {
    if (this.decisionForm.invalid) {
      this.decisionForm.markAllAsTouched();
      return;
    }

    const credit = this.decisionCredit();
    const action = this.decisionAction();

    if (!credit || !action) return;

    this.isSubmittingDecision.set(true);
    this.decisionErrorMessage.set(null);

    const payload: CreditDecisionRequestModel = {
      status: action === 'accept' ? CreditStatus.ACCEPTED : CreditStatus.REJECTED,
      reason: String(this.decisionForm.getRawValue().reason ?? '').trim(),
    };

    this.creditsService.makeDecision(credit.reference, payload).subscribe({
      next: () => {
        this.loadCredits();
        this.isSubmittingDecision.set(false);
        this.decisionCredit.set(null);
        this.decisionAction.set(null);

        this.showSuccess(
          action === 'accept'
            ? `Credit ${credit.reference} has been accepted.`
            : `Credit ${credit.reference} has been rejected.`
        );
      },
      error: (err) => {
        console.error(`Failed to ${action} credit:`, err);

        this.decisionErrorMessage.set(
          err?.error?.message ?? `Failed to ${action} credit ${credit.reference}.`
        );

        this.isSubmittingDecision.set(false);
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
    return normalizeCreditStatus(status);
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

  isPending(status: string | CreditStatus | undefined): boolean {
    return this.normalizeStatus(status) === CreditStatus.PENDING;
  }

  isAccepted(status: string | CreditStatus | undefined): boolean {
    return this.normalizeStatus(status) === CreditStatus.ACCEPTED;
  }

  isRejected(status: string | CreditStatus | undefined): boolean {
    return this.normalizeStatus(status) === CreditStatus.REJECTED;
  }

  isTelegramChannel(channel: string | CreditChannel | undefined): boolean {
    return normalizeCreditChannel(channel) === CreditChannel.TELEGRAM;
  }

  formatChannel(channel: string | CreditChannel | undefined): string {
    return this.isTelegramChannel(channel) ? 'Telegram' : 'Angular';
  }

  isFieldInvalid(fieldName: 'amount' | 'duration' | 'reason'): boolean {
    const control = this.creditForm.controls[fieldName];
    return control.invalid && (control.dirty || control.touched);
  }

  isDecisionReasonInvalid(): boolean {
    const control = this.decisionForm.controls.reason;
    return control.invalid && (control.dirty || control.touched);
  }

  private showSuccess(message: string): void {
    this.successMessage.set(message);
  }
}
