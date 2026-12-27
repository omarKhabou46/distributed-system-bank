export enum CreditStatus {
  PENDING = 'PENDING',
  ACCEPTED = 'ACCEPTED',
  REJECTED = 'REJECTED',
}

export enum CreditChannel {
  ANGULAR = 'ANGULAR',
  TELEGRAM = 'TELEGRAM',
}

export interface CreditRequestModel {
  amount: number;
  duration: number;
  reason: string;
}

export interface CreditDecisionRequestModel {
  status: CreditStatus;
  reason: string;
}

export interface CreditResponseModel {
  id: number | string;
  amount: number;
  reference: string;
  duration: number;
  customerEmail?: string;
  reason?: string;
  reasonOfCustomer?: string;
  reasonOfBank?: string | null;
  status: CreditStatus | string;
  channel?: CreditChannel | string;
  createdAt?: string | null;
  decidedAt?: string | null;
  clientName?: string;
}

export interface CreditDashboardModel {
  totalRequests: number;
  pendingCount: number;
  acceptedCount: number;
  rejectedCount: number;
  processedCount: number;
  averageProcessingDelaySeconds: number | null;
  averageProcessingDelayMinutes: number | null;
  totalRequestedAmount: number;
  angularCount: number;
  telegramCount: number;
  fromDate: string | null;
  toDate: string | null;
}

export interface DashboardPeriodFilter {
  from?: string | null;
  to?: string | null;
}
