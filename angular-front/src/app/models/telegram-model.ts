export interface TelegramLinkResponse {
  telegramLink: string;
  expiresAt: string;
  expiresInSeconds: number;
}

export interface TelegramLinkStatusResponse {
  linked: boolean;
  customerEmail: string | null;
  linkedAt: string | null;
}

export interface TelegramApiErrorResponse {
  timestamp?: string;
  status?: number;
  error?: string;
  code?: string;
  message?: string;
  path?: string;
}

export class TelegramServiceError extends Error {
  constructor(
    message: string,
    public readonly status?: number,
    public readonly code?: string,
    public readonly originalError?: unknown
  ) {
    super(message);
    this.name = 'TelegramServiceError';
  }
}
