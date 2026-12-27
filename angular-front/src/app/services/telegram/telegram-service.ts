import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { catchError, map, Observable, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  TelegramApiErrorResponse,
  TelegramLinkResponse,
  TelegramLinkStatusResponse,
  TelegramServiceError,
} from '../../models/telegram-model';

const ALLOWED_TELEGRAM_PREFIXES = ['https://t.me/', 'https://telegram.me/', 'tg://'] as const;

export function isValidTelegramLink(url: string | null | undefined): url is string {
  if (typeof url !== 'string') {
    return false;
  }
  const trimmed = url.trim();
  if (!trimmed) {
    return false;
  }
  return ALLOWED_TELEGRAM_PREFIXES.some((prefix) => trimmed.startsWith(prefix));
}

@Service()
export class TelegramService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiGatewayUrl}/api/chat-service/telegram`;

  /**
   * Requests a temporary Telegram linking URL from the backend (`POST /api/chat-service/telegram/link`).
   * The Keycloak Bearer token is automatically attached by `authInterceptor`
   * via `AuthService.getValidToken()` (never read from localStorage).
   */
  generateLink(): Observable<TelegramLinkResponse> {
    return this.http.post<TelegramLinkResponse>(`${this.baseUrl}/link`, {}).pipe(
      map((response) => {
        const telegramLink = response?.telegramLink?.trim();
        if (!isValidTelegramLink(telegramLink)) {
          throw new TelegramServiceError(
            'Le lien Telegram retourné par le serveur est invalide.'
          );
        }
        return {
          telegramLink,
          expiresAt: response.expiresAt,
          expiresInSeconds: Number(response.expiresInSeconds) || 0,
        };
      }),
      catchError((error: unknown) =>
        throwError(() => this.normalizeError(error, 'Impossible de générer le lien Telegram.'))
      )
    );
  }

  /**
   * Queries the backend for the confirmed Telegram association status (`GET /api/chat-service/telegram/link/status`).
   */
  getStatus(): Observable<TelegramLinkStatusResponse> {
    return this.http.get<TelegramLinkStatusResponse>(`${this.baseUrl}/link/status`).pipe(
      map((response) => ({
        linked: Boolean(response?.linked),
        customerEmail: response?.customerEmail ?? null,
        linkedAt: response?.linkedAt ?? null,
      })),
      catchError((error: unknown) =>
        throwError(() =>
          this.normalizeError(
            error,
            'Impossible de vérifier le statut de votre association Telegram.'
          )
        )
      )
    );
  }

  /**
   * Unlinks the Telegram account associated with the authenticated user (`DELETE /api/chat-service/telegram/link`).
   */
  unlinkAccount(): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/link`).pipe(
      catchError((error: unknown) =>
        throwError(() =>
          this.normalizeError(error, 'Impossible de dissocier votre compte Telegram.')
        )
      )
    );
  }

  private normalizeError(error: unknown, fallbackMessage: string): TelegramServiceError {
    if (error instanceof TelegramServiceError) {
      return error;
    }

    if (error instanceof HttpErrorResponse) {
      const apiError = this.extractApiError(error);
      const serverMessage = apiError.message;
      const code = apiError.code;

      if (error.status === 0) {
        return new TelegramServiceError(
          'Le service Telegram est actuellement injoignable. Vérifiez que la passerelle API et le service chatbot sont démarrés.',
          0,
          code,
          error
        );
      }

      if (error.status === 401) {
        return new TelegramServiceError(
          'Votre session a expiré. Veuillez vous reconnecter.',
          401,
          code,
          error
        );
      }

      if (error.status === 403) {
        return new TelegramServiceError(
          "Vous n'avez pas l'autorisation d'effectuer cette action.",
          403,
          code,
          error
        );
      }

      if (error.status === 404) {
        return new TelegramServiceError(
          serverMessage ?? "L'endpoint d'association Telegram est introuvable sur le serveur.",
          404,
          code,
          error
        );
      }

      if (error.status === 429) {
        return new TelegramServiceError(
          serverMessage ??
            'Trop de demandes de liaison ont été effectuées. Veuillez patienter avant de réessayer.',
          429,
          code,
          error
        );
      }

      if (error.status >= 500) {
        return new TelegramServiceError(
          serverMessage ?? 'Une erreur serveur est survenue. Veuillez réessayer plus tard.',
          error.status,
          code,
          error
        );
      }

      return new TelegramServiceError(serverMessage ?? fallbackMessage, error.status, code, error);
    }

    return new TelegramServiceError(fallbackMessage, undefined, undefined, error);
  }

  private extractApiError(error: HttpErrorResponse): { message: string | null; code?: string } {
    const payload = error.error;
    if (!payload) {
      return { message: null };
    }
    if (typeof payload === 'string') {
      const trimmed = payload.trim();
      return { message: trimmed.length > 0 && trimmed.length < 300 ? trimmed : null };
    }
    if (typeof payload === 'object') {
      const record = payload as TelegramApiErrorResponse & Record<string, unknown>;
      const code = typeof record.code === 'string' ? record.code : undefined;
      for (const key of ['message', 'detail', 'error']) {
        const value = record[key];
        if (typeof value === 'string' && value.trim().length > 0) {
          return { message: value.trim(), code };
        }
      }
      return { message: null, code };
    }
    return { message: null };
  }
}
