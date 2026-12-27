import {inject, Service} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {Observable} from 'rxjs';
import {Customer} from '../../models/customer-model';
import {environment} from '../../../environments/environment';

@Service()
export class CustomersService {


  private http = inject(HttpClient);
  private readonly url = `${environment.apiGatewayUrl}/api/customer-service`;


  getAllCustomers() : Observable<Customer[]> {
    return this.http.get<Customer[]>(this.url+"/public/customers");
  }



}
