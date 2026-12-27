import { inject, Service } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  CreditDashboardModel,
  CreditDecisionRequestModel,
  CreditRequestModel,
  CreditResponseModel,
  DashboardPeriodFilter,
} from '../../models/credit-model';
import { environment } from '../../../environments/environment';

@Service()
export class CreditsService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiGatewayUrl}/api/credit-service`;

  getAllCredits(period?: DashboardPeriodFilter): Observable<CreditResponseModel[]> {
    const params = this.buildPeriodParams(period);
    return this.http.get<CreditResponseModel[]>(`${this.baseUrl}`, { params });
  }

  getDashboard(period?: DashboardPeriodFilter): Observable<CreditDashboardModel> {
    const params = this.buildPeriodParams(period);
    return this.http.get<CreditDashboardModel>(`${this.baseUrl}/dashboard`, { params });
  }

  getMyCredits(): Observable<CreditResponseModel[]> {
    return this.http.get<CreditResponseModel[]>(`${this.baseUrl}/my-requests`);
  }

  getCreditByReference(reference: string): Observable<CreditResponseModel> {
    return this.http.get<CreditResponseModel>(`${this.baseUrl}/${encodeURIComponent(reference)}`);
  }

  createCredit(credit: CreditRequestModel): Observable<CreditResponseModel> {
    return this.http.post<CreditResponseModel>(`${this.baseUrl}`, credit);
  }

  makeDecision(
    reference: string,
    decision: CreditDecisionRequestModel
  ): Observable<CreditResponseModel> {
    return this.http.patch<CreditResponseModel>(
      `${this.baseUrl}/${encodeURIComponent(reference)}/decision`,
      decision
    );
  }

  private buildPeriodParams(period?: DashboardPeriodFilter): HttpParams {
    let params = new HttpParams();
    const from = period?.from?.trim();
    const to = period?.to?.trim();

    if (from) {
      params = params.set('from', from);
    }
    if (to) {
      params = params.set('to', to);
    }

    return params;
  }
}
