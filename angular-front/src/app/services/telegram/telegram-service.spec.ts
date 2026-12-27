import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { environment } from '../../../environments/environment';
import { AuthService } from '../../core/auth/auth.service';
import { authInterceptor } from '../../core/interceptors/auth.interceptor';
import { TelegramServiceError } from '../../models/telegram-model';
import { TelegramService } from './telegram-service';

describe('TelegramService', () => {
  let service: TelegramService;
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
      getValidToken: vi.fn().mockResolvedValue('client-keycloak-jwt'),
      clearSession: vi.fn(),
    };
    routerMock = {
      url: '/client/telegram',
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

    service = TestBed.inject(TelegramService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    vi.restoreAllMocks();
  });

  it('calls POST /api/chat-service/telegram/link with the Keycloak Bearer token from AuthService', async () => {
    const responsePromise = firstValueFrom(service.generateLink());

    await Promise.resolve();
    const req = httpMock.expectOne(`${environment.apiGatewayUrl}/api/chat-service/telegram/link`);
    expect(req.request.method).toBe('POST');
    expect(req.request.headers.get('Authorization')).toBe('Bearer client-keycloak-jwt');
    expect(authServiceMock.getValidToken).toHaveBeenCalledTimes(1);

    req.flush(
      {
        telegramLink: 'https://t.me/bank_moy_agent_bot?start=TEMP_CODE_123',
        expiresAt: '2026-12-27T15:30:00Z',
        expiresInSeconds: 300,
      },
      { status: 201, statusText: 'Created' }
    );

    const result = await responsePromise;
    expect(result).toEqual({
      telegramLink: 'https://t.me/bank_moy_agent_bot?start=TEMP_CODE_123',
      expiresAt: '2026-12-27T15:30:00Z',
      expiresInSeconds: 300,
    });
  });

  it('rejects non-Telegram URLs returned by the backend', async () => {
    const responsePromise = firstValueFrom(service.generateLink()).catch((err) => err);

    await Promise.resolve();
    const req = httpMock.expectOne(`${environment.apiGatewayUrl}/api/chat-service/telegram/link`);
    req.flush({
      telegramLink: 'https://malicious.example.com/phishing',
      expiresAt: '2026-12-27T15:30:00Z',
      expiresInSeconds: 300,
    });

    const error = await responsePromise;
    expect(error).toBeInstanceOf(TelegramServiceError);
    expect((error as TelegramServiceError).message).toContain('invalide');
  });

  it('calls GET /api/chat-service/telegram/link/status with the Keycloak Bearer token', async () => {
    const responsePromise = firstValueFrom(service.getStatus());

    await Promise.resolve();
    const req = httpMock.expectOne(
      `${environment.apiGatewayUrl}/api/chat-service/telegram/link/status`
    );
    expect(req.request.method).toBe('GET');
    expect(req.request.headers.get('Authorization')).toBe('Bearer client-keycloak-jwt');

    req.flush({
      linked: true,
      customerEmail: 'sara@ebank.ma',
      linkedAt: '2026-12-27T14:55:00Z',
    });

    const result = await responsePromise;
    expect(result).toEqual({
      linked: true,
      customerEmail: 'sara@ebank.ma',
      linkedAt: '2026-12-27T14:55:00Z',
    });
  });

  it('calls DELETE /api/chat-service/telegram/link to unlink the Telegram account', async () => {
    const responsePromise = firstValueFrom(service.unlinkAccount());

    await Promise.resolve();
    const req = httpMock.expectOne(`${environment.apiGatewayUrl}/api/chat-service/telegram/link`);
    expect(req.request.method).toBe('DELETE');
    expect(req.request.headers.get('Authorization')).toBe('Bearer client-keycloak-jwt');

    req.flush(null, { status: 204, statusText: 'No Content' });
    await responsePromise;
  });

  it('normalizes backend ApiErrorResponse into TelegramServiceError with status and code', async () => {
    const responsePromise = firstValueFrom(service.generateLink()).catch((err) => err);

    await Promise.resolve();
    const req = httpMock.expectOne(`${environment.apiGatewayUrl}/api/chat-service/telegram/link`);
    req.flush(
      {
        status: 503,
        code: 'TELEGRAM_BOT_UNAVAILABLE',
        message: 'Service temporairement indisponible',
      },
      { status: 503, statusText: 'Service Unavailable' }
    );

    const error = await responsePromise;
    expect(error).toBeInstanceOf(TelegramServiceError);
    expect((error as TelegramServiceError).status).toBe(503);
    expect((error as TelegramServiceError).code).toBe('TELEGRAM_BOT_UNAVAILABLE');
    expect((error as TelegramServiceError).message).toBe('Service temporairement indisponible');
  });
});
