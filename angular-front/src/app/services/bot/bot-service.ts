import { inject, NgZone, Service } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthService } from '../../core/auth/auth.service';

export interface ChatStreamEvent {
  type: 'sent' | 'response' | 'complete' | 'other';
  content?: string;
}

@Service()
export class BotService {
  private http = inject(HttpClient);
  private authService = inject(AuthService);
  private path = `${environment.apiGatewayUrl}/api/chat-service`;
  private zone = inject(NgZone);

  chat(message: string, conversationId: string): Observable<string> {
    return this.http.get(this.path + '/chat', {
      params: {
        message: message,
        conversationId: conversationId,
      },
      responseType: 'text',
    });
  }

  chatStream(message: string, conversationId: string): Observable<string> {
    return new Observable<string>((observer) => {
      const url = `${this.path}/chatStream?message=${encodeURIComponent(message)}&conversationId=${encodeURIComponent(conversationId)}`;
      const controller = new AbortController();

      const emitSseEvent = (rawEvent: string) => {
        const lines = rawEvent.split(/\r?\n/);
        const dataLines: string[] = [];

        for (const line of lines) {
          if (line.startsWith('data:')) {
            // Keep leading spaces after "data:" because Spring WebFlux writes
            // "data:<token>" without a separator space, while EventSource strips it.
            dataLines.push(line.slice(5));
          }
        }

        if (dataLines.length > 0) {
          const payload = dataLines.join('\n');
          this.zone.run(() => observer.next(payload));
        }
      };

      (async () => {
        try {
          const token = await this.authService.getValidToken();
          const headers: Record<string, string> = {
            Accept: 'text/event-stream',
          };
          if (token) {
            headers['Authorization'] = `Bearer ${token}`;
          }

          const response = await fetch(url, {
            method: 'GET',
            headers,
            signal: controller.signal,
          });

          if (!response.ok || !response.body) {
            throw new Error(`HTTP ${response.status}`);
          }

          const reader = response.body.getReader();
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
              if (rawEvent.length > 0) {
                emitSseEvent(rawEvent);
              }
            }
          }

          buffer += decoder.decode();
          if (buffer.trim().length > 0) {
            emitSseEvent(buffer);
          }

          this.zone.run(() => observer.complete());
        } catch (err) {
          if (controller.signal.aborted) {
            return;
          }
          this.zone.run(() => observer.error(err));
        }
      })();

      return () => controller.abort();
    });
  }
}
