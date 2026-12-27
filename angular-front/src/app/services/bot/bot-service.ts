import { inject, NgZone, Service } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthService } from '../../core/auth/auth.service';

export interface ChatStreamEvent {
  type: 'sent' | 'response' | 'complete' | 'other';
  content?: string;
}

export class ChatStreamError extends Error {
  constructor(
    message: string,
    public readonly status?: number,
    public readonly details?: string
  ) {
    super(message);
    this.name = 'ChatStreamError';
  }
}

@Service()
export class BotService {
  private readonly http = inject(HttpClient);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly zone = inject(NgZone);
  private readonly path = `${environment.apiGatewayUrl}/api/chat-service/admin`;

  chat(message: string, conversationId: string): Observable<string> {
    return this.http.get(`${this.path}/chat`, {
      params: {
        message,
        conversationId,
      },
      responseType: 'text',
    });
  }

  chatStream(message: string, conversationId: string): Observable<string> {
    return new Observable<string>((observer) => {
      const url = `${this.path}/chatStream?message=${encodeURIComponent(message)}&conversationId=${encodeURIComponent(conversationId)}`;
      const controller = new AbortController();
      let reader: ReadableStreamDefaultReader<Uint8Array> | null = null;

      const emitSseEvent = (rawEvent: string): boolean => {
        const lines = rawEvent.split(/\r?\n/);
        const dataLines: string[] = [];
        let eventName = 'message';

        for (const line of lines) {
          if (line.startsWith(':')) {
            // SSE comment / keepalive frame
            continue;
          }
          if (line.startsWith('event:')) {
            eventName = line.slice(6).trim();
            continue;
          }
          if (line.startsWith('data:')) {
            // Keep leading spaces after "data:" because Spring writes
            // "data:<token>" without a separator space, while EventSource strips it.
            dataLines.push(line.slice(5));
          }
        }

        if (eventName === 'error') {
          const detail = dataLines.join('\n').trim() || 'Stream error event received from server.';
          this.zone.run(() =>
            observer.error(new ChatStreamError(detail, undefined, detail))
          );
          return false;
        }

        if (dataLines.length > 0) {
          const payload = dataLines.join('\n');
          this.zone.run(() => observer.next(payload));
        }
        return true;
      };

      (async () => {
        try {
          const token = await this.authService.getValidToken();
          if (!token) {
            this.handleUnauthorized();
            throw new ChatStreamError(
              'Your session has expired. Please sign in again.',
              401
            );
          }

          const response = await fetch(url, {
            method: 'GET',
            headers: {
              Accept: 'text/event-stream',
              Authorization: `Bearer ${token}`,
            },
            cache: 'no-store',
            signal: controller.signal,
          });

          if (!response.ok) {
            const responseText = await this.safeReadErrorBody(response);
            if (response.status === 401) {
              this.handleUnauthorized();
            } else if (response.status === 403) {
              this.handleForbidden();
            }
            throw new ChatStreamError(
              `Chat stream request failed with HTTP ${response.status}`,
              response.status,
              responseText
            );
          }

          if (!response.body) {
            throw new ChatStreamError(
              'Streaming response body is empty or unsupported by this browser.',
              response.status
            );
          }

          reader = response.body.getReader();
          const decoder = new TextDecoder('utf-8');
          let buffer = '';

          while (true) {
            const { value, done } = await reader.read();
            if (done) {
              break;
            }

            buffer += decoder.decode(value, { stream: true });
            const events = buffer.split(/\r?\n\r?\n/);
            buffer = events.pop() ?? '';

            for (const rawEvent of events) {
              if (rawEvent.length > 0 && !emitSseEvent(rawEvent)) {
                return;
              }
            }
          }

          buffer += decoder.decode();
          if (buffer.trim().length > 0 && !emitSseEvent(buffer)) {
            return;
          }

          this.zone.run(() => observer.complete());
        } catch (err) {
          if (controller.signal.aborted) {
            return;
          }
          console.error('[BotService.chatStream] Stream failed:', err);
          this.zone.run(() => observer.error(err));
        } finally {
          if (reader) {
            try {
              reader.releaseLock();
            } catch {
              // Ignore if reader lock was already released
            }
          }
        }
      })();

      return () => {
        controller.abort();
        if (reader) {
          void reader.cancel().catch(() => undefined);
        }
      };
    });
  }

  private async safeReadErrorBody(response: Response): Promise<string | undefined> {
    try {
      const text = await response.text();
      return text.trim() || undefined;
    } catch {
      return undefined;
    }
  }

  private handleUnauthorized(): void {
    this.authService.clearSession();
    const currentUrl = this.router.url;
    if (!currentUrl.startsWith('/login')) {
      this.zone.run(() => {
        void this.router.navigate(['/login'], {
          queryParams: {
            reason: 'session_expired',
            ...(currentUrl && currentUrl !== '/' ? { returnUrl: currentUrl } : {}),
          },
        });
      });
    }
  }

  private handleForbidden(): void {
    if (!this.router.url.startsWith('/unauthorized')) {
      this.zone.run(() => {
        void this.router.navigate(['/unauthorized']);
      });
    }
  }
}
