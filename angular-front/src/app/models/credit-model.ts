export enum CreditStatus {
  PENDING = 'PENDING',
  ACCEPTED = 'ACCEPTED',
  REJECTED = 'REJECTED',
}

export interface CreditRequestModel {
  amount: number;
  duration: number;
  clientId: string;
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
  customerId?: string;
  reason?: string;
  reasonOfCustomer?: string;
  status: CreditStatus | string;
  createdAt?: string;
  clientName?: string;
}
