import {inject, Service} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {Observable} from 'rxjs';
import {AccountsResponseModel} from '../../models/accounts-model';
import {environment} from '../../../environments/environment';

@Service()
export class AccountsService {

  private http = inject(HttpClient);
  private path = `${environment.apiGatewayUrl}/api/bank-account-service`;

  getAllAccounts(): Observable<AccountsResponseModel[]> {
    return this.http.get<AccountsResponseModel[]>(this.path + "/public/accounts");
  }

}
