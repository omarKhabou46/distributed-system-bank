import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { environment } from '../../../environments/environment';
import { AuthService } from '../auth/auth.service';
import { authInterceptor } from './auth.interceptor';

describe('authInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let authServiceMock: {
    getValidToken: ReturnType<typeof vi.fn>;
    clearSession: ReturnType<typeof vi.fn>;
  };
  let routerMock: {
    url: string;
    navigate: ReturnType<typeof vi.fn>;
  };

  beforeEach(() => {
    authServiceMock = {
      getValidToken: vi.fn().mockResolvedValue('jwt-access-token-123'),
      clearSession: vi.fn(),
    };
    routerMock = {
      url: '/client/accounts',
      navigate: vi.fn().mockResolvedValue(true),
    };

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: authServiceMock },
        { provide: Router, useValue: routerMock },
      ],
    });

    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('adds Authorization Bearer header to API Gateway requests', async () => {
    const requestPromise = firstValueFrom(
      http.get(`${environment.apiGatewayUrl}/api/customer-service/public/customers`)
    );

    await Promise.resolve();
    const req = httpMock.expectOne(
      `${environment.apiGatewayUrl}/api/customer-service/public/customers`
    );
    expect(req.request.headers.get('Authorization')).toBe('Bearer jwt-access-token-123');
    req.flush([]);
    await requestPromise;
  });

  it('does NOT modify requests targeting Keycloak', async () => {
    const keycloakEndpoint = `${environment.keycloak.url}/realms/${environment.keycloak.realm}/.well-known/openid-configuration`;
    const requestPromise = firstValueFrom(http.get(keycloakEndpoint));

    const req = httpMock.expectOne(keycloakEndpoint);
    expect(req.request.headers.has('Authorization')).toBe(false);
    expect(authServiceMock.getValidToken).not.toHaveBeenCalled();
    req.flush({});
    await requestPromise;
  });

  it('does NOT modify requests targeting external third-party URLs', async () => {
    const externalUrl = 'https://api.external.example.com/status';
    const requestPromise = firstValueFrom(http.get(externalUrl));

    const req = httpMock.expectOne(externalUrl);
    expect(req.request.headers.has('Authorization')).toBe(false);
    req.flush({});
    await requestPromise;
  });

  it('clears session and redirects to /login on HTTP 401', async () => {
    const requestPromise = firstValueFrom(
      http.get(`${environment.apiGatewayUrl}/api/bank-account-service/public/accounts`)
    ).catch((err) => err);

    await Promise.resolve();
    const req = httpMock.expectOne(
      `${environment.apiGatewayUrl}/api/bank-account-service/public/accounts`
    );
    req.flush('Unauthorized', { status: 401, statusText: 'Unauthorized' });

    await requestPromise;
    expect(authServiceMock.clearSession).toHaveBeenCalled();
    expect(routerMock.navigate).toHaveBeenCalledWith(['/login'], {
      queryParams: { reason: 'session_expired', returnUrl: '/client/accounts' },
    });
  });

  it('redirects to /unauthorized on HTTP 403', async () => {
    const requestPromise = firstValueFrom(
      http.get(`${environment.apiGatewayUrl}/api/customer-service/public/customers`)
    ).catch((err) => err);

    await Promise.resolve();
    const req = httpMock.expectOne(
      `${environment.apiGatewayUrl}/api/customer-service/public/customers`
    );
    req.flush('Forbidden', { status: 403, statusText: 'Forbidden' });

    await requestPromise;
    expect(routerMock.navigate).toHaveBeenCalledWith(['/unauthorized']);
  });
});
