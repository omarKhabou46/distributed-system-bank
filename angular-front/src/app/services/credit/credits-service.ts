import { inject, Service } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  CreditDecisionRequestModel,
  CreditRequestModel,
  CreditResponseModel,
} from '../../models/credit-model';

@Service()
export class CreditsService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = 'http://localhost:8060/api/credit-service';

  getAllCredits(): Observable<CreditResponseModel[]> {
    return this.http.get<CreditResponseModel[]>(`${this.baseUrl}`);
  }

  createCredit(credit: CreditRequestModel): Observable<CreditResponseModel> {
    return this.http.post<CreditResponseModel>(`${this.baseUrl}`, credit);
  }

  makeDecision(
    reference:  string,
    decision: CreditDecisionRequestModel
  ): Observable<CreditResponseModel> {
    return this.http.patch<CreditResponseModel>(`${this.baseUrl}/${reference}/decision`, decision);
  }

}
