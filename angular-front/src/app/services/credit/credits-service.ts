import { inject, Service } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import {CreditRequestModel, CreditRequestResponseModel} from '../../models/credit-model';

@Service()
export class CreditsService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = 'http://localhost:8060/api/credit-service';

  getAllCredits(): Observable<CreditRequestResponseModel[]> {
    return this.http.get<CreditRequestResponseModel[]>(this.baseUrl);
  }

  createCredit(credit: CreditRequestModel): Observable<CreditRequestResponseModel> {
    return this.http.post<CreditRequestResponseModel>(this.baseUrl, credit);
  }

  acceptCredit(id: number | string): Observable<CreditRequestResponseModel> {
    return this.http.put<CreditRequestResponseModel>(`${this.baseUrl}/credits/${id}/accept`, {});
  }

  rejectCredit(id: number | string): Observable<CreditRequestResponseModel> {
    return this.http.put<CreditRequestResponseModel>(`${this.baseUrl}/credits/${id}/reject`, {});
  }
}
