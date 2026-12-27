import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { environment } from '../../../environments/environment';
import { AuthService } from '../../core/auth/auth.service';
import { BotService, ChatStreamError } from './bot-service';

describe('BotService', () => {
  let service: BotService;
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
      getValidToken: vi.fn().mockResolvedValue('admin-jwt-token'),
      clearSession: vi.fn(),
    };
    routerMock = {
      url: '/admin/botUi',
      navigate: vi.fn().mockResolvedValue(true),
    };

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        { provide: AuthService, useValue: authServiceMock },
        { provide: Router, useValue: routerMock },
      ],
    });

    service = TestBed.inject(BotService);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('sends Authorization Bearer token and emits SSE chunks progressively', async () => {
    const encoder = new TextEncoder();
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(encoder.encode('data:Hello\n\n'));
        controller.enqueue(encoder.encode('data: world!\n\n'));
        controller.close();
      },
    });

    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(stream, {
        status: 200,
        headers: { 'Content-Type': 'text/event-stream' },
      })
    );

    const chunks: string[] = [];
    await new Promise<void>((resolve, reject) => {
      service.chatStream('hi', 'admin').subscribe({
        next: (chunk) => chunks.push(chunk),
        error: reject,
        complete: resolve,
      });
    });

    expect(fetchSpy).toHaveBeenCalledWith(
      `${environment.apiGatewayUrl}/api/chat-service/admin/chatStream?message=hi&conversationId=admin`,
      expect.objectContaining({
        method: 'GET',
        cache: 'no-store',
        headers: {
          Accept: 'text/event-stream',
          Authorization: 'Bearer admin-jwt-token',
        },
      })
    );
    expect(chunks).toEqual(['Hello', ' world!']);
  });

  it('propagates HTTP 403 error and redirects to /unauthorized', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response('Forbidden', { status: 403, statusText: 'Forbidden' })
    );

    const receivedError = await new Promise<unknown>((resolve) => {
      service.chatStream('hi', 'client').subscribe({
        error: (err) => resolve(err),
      });
    });

    expect(receivedError).toBeInstanceOf(ChatStreamError);
    expect((receivedError as ChatStreamError).status).toBe(403);
    expect(routerMock.navigate).toHaveBeenCalledWith(['/unauthorized']);
  });

  it('clears session and redirects to /login on HTTP 401', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response('Unauthorized', { status: 401, statusText: 'Unauthorized' })
    );

    const receivedError = await new Promise<unknown>((resolve) => {
      service.chatStream('hi', 'admin').subscribe({
        error: (err) => resolve(err),
      });
    });

    expect(receivedError).toBeInstanceOf(ChatStreamError);
    expect((receivedError as ChatStreamError).status).toBe(401);
    expect(authServiceMock.clearSession).toHaveBeenCalled();
    expect(routerMock.navigate).toHaveBeenCalledWith(['/login'], {
      queryParams: { reason: 'session_expired', returnUrl: '/admin/botUi' },
    });
  });
});
