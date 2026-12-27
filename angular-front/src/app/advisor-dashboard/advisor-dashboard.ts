import { Component, computed, HostListener, inject, OnInit, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { forkJoin } from 'rxjs';
import {
  CreditChannel,
  CreditDashboardModel,
  CreditDecisionRequestModel,
  CreditResponseModel,
  CreditStatus,
  DashboardPeriodFilter,
} from '../models/credit-model';
import { CreditsService } from '../services/credit/credits-service';
import {
  buildDateRangePreset,
  calculatePercentage,
  computeRequestDelaySeconds,
  DateRangePreset,
  formatProcessingDelay,
  normalizeCreditChannel,
  normalizeCreditStatus,
} from '../credits/credit-metrics.utils';

type StatusFilter = 'ALL' | CreditStatus;
type ChannelFilter = 'ALL' | CreditChannel;
type DecisionAction = 'accept' | 'reject';

const EMPTY_DASHBOARD: CreditDashboardModel = {
  totalRequests: 0,
  pendingCount: 0,
  acceptedCount: 0,
  rejectedCount: 0,
  processedCount: 0,
  averageProcessingDelaySeconds: null,
  averageProcessingDelayMinutes: null,
  totalRequestedAmount: 0,
  angularCount: 0,
  telegramCount: 0,
  fromDate: null,
  toDate: null,
};

@Component({
  imports: [ReactiveFormsModule, DecimalPipe, DatePipe],
  selector: 'app-advisor-dashboard',
  styleUrl: './advisor-dashboard.css',
  templateUrl: './advisor-dashboard.html',
})
export class AdvisorDashboard implements OnInit {
  private readonly creditsService = inject(CreditsService);
  private readonly fb = inject(FormBuilder);

  readonly CreditStatus = CreditStatus;
  readonly CreditChannel = CreditChannel;

  dashboard = signal<CreditDashboardModel>(EMPTY_DASHBOARD);
  credits = signal<CreditResponseModel[]>([]);
  isLoading = signal<boolean>(true);
  errorMessage = signal<string | null>(null);
  successMessage = signal<string | null>(null);

  // Submission period filter state
  fromDate = signal<string>('');
  toDate = signal<string>('');
  activePreset = signal<DateRangePreset>('ALL');
  dateValidationError = signal<string | null>(null);

  // Table filter state
  searchTerm = signal<string>('');
  selectedStatus = signal<StatusFilter>('ALL');
  selectedChannel = signal<ChannelFilter>('ALL');

  // Decision modal state
  decisionCredit = signal<CreditResponseModel | null>(null);
  decisionAction = signal<DecisionAction | null>(null);
  isSubmittingDecision = signal<boolean>(false);
  decisionErrorMessage = signal<string | null>(null);

  decisionForm = this.fb.group({
    reason: ['', [Validators.required, Validators.minLength(3)]],
  });

  readonly formattedAverageDelay = computed(() =>
    formatProcessingDelay(this.dashboard().averageProcessingDelaySeconds)
  );

  readonly pendingShare = computed(() =>
    calculatePercentage(this.dashboard().pendingCount, this.dashboard().totalRequests)
  );

  readonly acceptedShare = computed(() =>
    calculatePercentage(this.dashboard().acceptedCount, this.dashboard().totalRequests)
  );

  readonly rejectedShare = computed(() =>
    calculatePercentage(this.dashboard().rejectedCount, this.dashboard().totalRequests)
  );

  readonly approvalRate = computed(() =>
    calculatePercentage(this.dashboard().acceptedCount, this.dashboard().processedCount)
  );

  readonly angularShare = computed(() =>
    calculatePercentage(this.dashboard().angularCount, this.dashboard().totalRequests)
  );

  readonly telegramShare = computed(() =>
    calculatePercentage(this.dashboard().telegramCount, this.dashboard().totalRequests)
  );

  readonly activePeriodLabel = computed(() => {
    const from = this.fromDate().trim();
    const to = this.toDate().trim();
    if (!from && !to) {
      return 'All submission dates';
    }
    if (from && to) {
      return from === to ? `Submitted on ${from}` : `${from} → ${to}`;
    }
    if (from) {
      return `From ${from}`;
    }
    return `Until ${to}`;
  });

  readonly hasDateFilter = computed(() => Boolean(this.fromDate().trim() || this.toDate().trim()));

  readonly filteredCredits = computed(() => {
    const query = this.searchTerm().trim().toLowerCase();
    const statusFilter = this.selectedStatus();
    const channelFilter = this.selectedChannel();

    return this.credits().filter((credit) => {
      if (statusFilter !== 'ALL' && normalizeCreditStatus(credit.status) !== statusFilter) {
        return false;
      }
      if (channelFilter !== 'ALL' && normalizeCreditChannel(credit.channel) !== channelFilter) {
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
        String(credit.channel ?? '').toLowerCase().includes(query)
      );
    });
  });

  ngOnInit(): void {
    this.loadDashboardData();
  }

  @HostListener('document:keydown.escape')
  onEscapeKey(): void {
    if (this.decisionCredit() && !this.isSubmittingDecision()) {
      this.closeDecisionModal();
    }
  }

  loadDashboardData(): void {
    const from = this.fromDate().trim();
    const to = this.toDate().trim();

    if (from && to && from > to) {
      this.dateValidationError.set('Start date must be on or before the end date.');
      return;
    }

    this.dateValidationError.set(null);
    this.isLoading.set(true);
    this.errorMessage.set(null);

    const period: DashboardPeriodFilter = {
      from: from || null,
      to: to || null,
    };

    forkJoin({
      dashboard: this.creditsService.getDashboard(period),
      credits: this.creditsService.getAllCredits(period),
    }).subscribe({
      next: ({ dashboard, credits }) => {
        this.dashboard.set(dashboard ?? EMPTY_DASHBOARD);
        this.credits.set(credits ?? []);
        this.isLoading.set(false);
      },
      error: (err) => {
        console.error('Failed to load advisor dashboard:', err);
        const status = err?.status;
        if (status === 403) {
          this.errorMessage.set(
            'Access denied. Only advisors (ADMIN role) can access the credit dashboard.'
          );
        } else if (status === 400 && err?.error?.message) {
          this.errorMessage.set(err.error.message);
        } else {
          this.errorMessage.set(
            'Failed to load advisor dashboard metrics. Please verify credit-service and API Gateway are running.'
          );
        }
        this.isLoading.set(false);
      },
    });
  }

  applyPreset(preset: Exclude<DateRangePreset, 'CUSTOM'>): void {
    const range = buildDateRangePreset(preset);
    this.fromDate.set(range.from);
    this.toDate.set(range.to);
    this.activePreset.set(preset);
    this.dateValidationError.set(null);
    this.loadDashboardData();
  }

  onFromDateChange(event: Event): void {
    this.fromDate.set((event.target as HTMLInputElement).value);
    this.activePreset.set(this.fromDate() || this.toDate() ? 'CUSTOM' : 'ALL');
    this.dateValidationError.set(null);
  }

  onToDateChange(event: Event): void {
    this.toDate.set((event.target as HTMLInputElement).value);
    this.activePreset.set(this.fromDate() || this.toDate() ? 'CUSTOM' : 'ALL');
    this.dateValidationError.set(null);
  }

  applyCustomPeriod(): void {
    this.loadDashboardData();
  }

  resetPeriodFilter(): void {
    this.applyPreset('ALL');
  }

  onSearch(event: Event): void {
    this.searchTerm.set((event.target as HTMLInputElement).value);
  }

  setStatusFilter(status: StatusFilter): void {
    this.selectedStatus.set(status);
  }

  setChannelFilter(channel: ChannelFilter): void {
    this.selectedChannel.set(channel);
  }

  clearTableFilters(): void {
    this.searchTerm.set('');
    this.selectedStatus.set('ALL');
    this.selectedChannel.set('ALL');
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
    if (this.isSubmittingDecision()) {
      return;
    }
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
    if (!credit || !action) {
      return;
    }

    this.isSubmittingDecision.set(true);
    this.decisionErrorMessage.set(null);

    const payload: CreditDecisionRequestModel = {
      status: action === 'accept' ? CreditStatus.ACCEPTED : CreditStatus.REJECTED,
      reason: String(this.decisionForm.getRawValue().reason ?? '').trim(),
    };

    this.creditsService.makeDecision(credit.reference, payload).subscribe({
      next: () => {
        this.isSubmittingDecision.set(false);
        this.decisionCredit.set(null);
        this.decisionAction.set(null);
        this.successMessage.set(
          action === 'accept'
            ? `Credit ${credit.reference} has been accepted. Dashboard indicators updated.`
            : `Credit ${credit.reference} has been rejected. Dashboard indicators updated.`
        );
        this.loadDashboardData();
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

  dismissSuccess(): void {
    this.successMessage.set(null);
  }

  isPending(status: string | CreditStatus | undefined): boolean {
    return normalizeCreditStatus(status) === CreditStatus.PENDING;
  }

  isAccepted(status: string | CreditStatus | undefined): boolean {
    return normalizeCreditStatus(status) === CreditStatus.ACCEPTED;
  }

  isRejected(status: string | CreditStatus | undefined): boolean {
    return normalizeCreditStatus(status) === CreditStatus.REJECTED;
  }

  formatStatus(status: string | CreditStatus | undefined): string {
    switch (normalizeCreditStatus(status)) {
      case CreditStatus.ACCEPTED:
        return 'Accepted';
      case CreditStatus.REJECTED:
        return 'Rejected';
      default:
        return 'Pending';
    }
  }

  isTelegramChannel(channel: string | CreditChannel | undefined): boolean {
    return normalizeCreditChannel(channel) === CreditChannel.TELEGRAM;
  }

  formatChannel(channel: string | CreditChannel | undefined): string {
    return this.isTelegramChannel(channel) ? 'Telegram' : 'Angular';
  }

  formatRequestDelay(credit: CreditResponseModel): string {
    const delaySeconds = computeRequestDelaySeconds(credit.createdAt, credit.decidedAt);
    return formatProcessingDelay(delaySeconds);
  }

  isDecisionReasonInvalid(): boolean {
    const control = this.decisionForm.controls.reason;
    return control.invalid && (control.dirty || control.touched);
  }
}
