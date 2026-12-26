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

export interface CreditRequestResponseModel {
  id: number;
  reference: string;
  customerId: string;
  amount: number;
  duration: number;
  status: CreditStatus | string;
  reasonOfCustomer?: string;
  reasonOfBank?: string;
  createdAt?: string;
}
