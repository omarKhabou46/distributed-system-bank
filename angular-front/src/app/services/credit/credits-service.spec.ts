import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { environment } from '../../../environments/environment';
import { AuthService } from '../../core/auth/auth.service';
import { authInterceptor } from '../../core/interceptors/auth.interceptor';
import { CreditChannel, CreditDashboardModel, CreditStatus } from '../../models/credit-model';
import { CreditsService } from './credits-service';

describe('CreditsService', () => {
  let service: CreditsService;
  let httpMock: HttpTestingController;
  let authServiceMock: {
    getValidToken: ReturnType<typeof vi.fn>;
    clearSession: ReturnType<typeof vi.fn>;
  };

  beforeEach(() => {
    authServiceMock = {
      getValidToken: vi.fn().mockResolvedValue('advisor-keycloak-jwt'),
      clearSession: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: authServiceMock },
        { provide: Router, useValue: { url: '/admin/dashboard', navigate: vi.fn() } },
      ],
    });

    service = TestBed.inject(CreditsService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    vi.restoreAllMocks();
  });

  it('calls GET /api/credit-service/dashboard without query params when no period is specified', async () => {
    const dashboardPayload: CreditDashboardModel = {
      totalRequests: 4,
      pendingCount: 1,
      acceptedCount: 2,
      rejectedCount: 1,
      processedCount: 3,
      averageProcessingDelaySeconds: 1800,
      averageProcessingDelayMinutes: 30,
      totalRequestedAmount: 95000,
      angularCount: 2,
      telegramCount: 2,
      fromDate: null,
      toDate: null,
    };

    const resultPromise = firstValueFrom(service.getDashboard());
    await Promise.resolve();

    const req = httpMock.expectOne(`${environment.apiGatewayUrl}/api/credit-service/dashboard`);
    expect(req.request.method).toBe('GET');
    expect(req.request.headers.get('Authorization')).toBe('Bearer advisor-keycloak-jwt');
    expect(req.request.params.keys()).toEqual([]);

    req.flush(dashboardPayload);
    expect(await resultPromise).toEqual(dashboardPayload);
  });

  it('passes from and to query parameters to GET /api/credit-service/dashboard', async () => {
    const resultPromise = firstValueFrom(
      service.getDashboard({ from: '2026-12-01', to: '2026-12-27' })
    );
    await Promise.resolve();

    const req = httpMock.expectOne(
      (r) =>
        r.url === `${environment.apiGatewayUrl}/api/credit-service/dashboard` &&
        r.params.get('from') === '2026-12-01' &&
        r.params.get('to') === '2026-12-27'
    );
    expect(req.request.method).toBe('GET');

    req.flush({
      totalRequests: 2,
      pendingCount: 1,
      acceptedCount: 1,
      rejectedCount: 0,
      processedCount: 1,
      averageProcessingDelaySeconds: 600,
      averageProcessingDelayMinutes: 10,
      totalRequestedAmount: 35000,
      angularCount: 1,
      telegramCount: 1,
      fromDate: '2026-12-01T00:00:00',
      toDate: '2026-12-27T23:59:59.999999999',
    });

    const result = await resultPromise;
    expect(result.telegramCount).toBe(1);
    expect(result.angularCount).toBe(1);
  });

  it('passes submission period params to GET /api/credit-service', async () => {
    const resultPromise = firstValueFrom(
      service.getAllCredits({ from: '2026-12-20', to: '2026-12-27' })
    );
    await Promise.resolve();

    const req = httpMock.expectOne(
      (r) =>
        r.url === `${environment.apiGatewayUrl}/api/credit-service` &&
        r.params.get('from') === '2026-12-20' &&
        r.params.get('to') === '2026-12-27'
    );
    expect(req.request.method).toBe('GET');

    req.flush([
      {
        id: 1,
        reference: 'CR-1234ABCD',
        amount: 20000,
        duration: 24,
        status: CreditStatus.PENDING,
        channel: CreditChannel.TELEGRAM,
        customerEmail: 'client1@ebank.ma',
      },
    ]);

    const result = await resultPromise;
    expect(result).toHaveLength(1);
    expect(result[0].channel).toBe(CreditChannel.TELEGRAM);
  });

  it('sends PATCH /api/credit-service/{reference}/decision with decision payload', async () => {
    const resultPromise = firstValueFrom(
      service.makeDecision('CR-9988AA11', {
        status: CreditStatus.ACCEPTED,
        reason: 'Solvent profile',
      })
    );
    await Promise.resolve();

    const req = httpMock.expectOne(
      `${environment.apiGatewayUrl}/api/credit-service/CR-9988AA11/decision`
    );
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({
      status: CreditStatus.ACCEPTED,
      reason: 'Solvent profile',
    });

    req.flush({
      id: 7,
      reference: 'CR-9988AA11',
      amount: 15000,
      duration: 12,
      status: CreditStatus.ACCEPTED,
      reasonOfBank: 'Solvent profile',
    });

    const result = await resultPromise;
    expect(result.status).toBe(CreditStatus.ACCEPTED);
  });
});
