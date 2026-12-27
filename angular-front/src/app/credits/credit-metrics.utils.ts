import { CreditChannel, CreditStatus } from '../models/credit-model';

export type DateRangePreset = 'ALL' | 'TODAY' | 'LAST_7_DAYS' | 'LAST_30_DAYS' | 'CUSTOM';

export function normalizeCreditStatus(status: string | CreditStatus | undefined): CreditStatus {
  const value = String(status ?? 'PENDING').toUpperCase();
  if (value === 'ACCEPTED' || value === 'APPROVED') {
    return CreditStatus.ACCEPTED;
  }
  if (value === 'REJECTED' || value === 'REFUSED' || value === 'DECLINED') {
    return CreditStatus.REJECTED;
  }
  return CreditStatus.PENDING;
}

export function normalizeCreditChannel(channel: string | CreditChannel | undefined): CreditChannel {
  return String(channel ?? 'ANGULAR').toUpperCase() === CreditChannel.TELEGRAM
    ? CreditChannel.TELEGRAM
    : CreditChannel.ANGULAR;
}

/**
 * Formats a processing duration in seconds into a concise, human-readable label.
 * Returns "—" when no processed requests exist (null/undefined/negative).
 */
export function formatProcessingDelay(delaySeconds: number | null | undefined): string {
  if (delaySeconds === null || delaySeconds === undefined || Number.isNaN(delaySeconds) || delaySeconds < 0) {
    return '—';
  }

  if (delaySeconds === 0) {
    return '0s';
  }

  if (delaySeconds < 1) {
    return '< 1s';
  }

  const totalSeconds = Math.round(delaySeconds);

  if (totalSeconds < 60) {
    return `${totalSeconds}s`;
  }

  const totalMinutes = Math.floor(totalSeconds / 60);
  const remainingSeconds = totalSeconds % 60;

  if (totalMinutes < 60) {
    return remainingSeconds > 0 ? `${totalMinutes}m ${remainingSeconds}s` : `${totalMinutes}m`;
  }

  const totalHours = Math.floor(totalMinutes / 60);
  const remainingMinutes = totalMinutes % 60;

  if (totalHours < 24) {
    return remainingMinutes > 0 ? `${totalHours}h ${remainingMinutes}m` : `${totalHours}h`;
  }

  const days = Math.floor(totalHours / 24);
  const remainingHours = totalHours % 24;
  return remainingHours > 0 ? `${days}d ${remainingHours}h` : `${days}d`;
}

export function computeRequestDelaySeconds(
  createdAt?: string | null,
  decidedAt?: string | null
): number | null {
  if (!createdAt || !decidedAt) {
    return null;
  }

  const startMs = Date.parse(createdAt);
  const endMs = Date.parse(decidedAt);

  if (Number.isNaN(startMs) || Number.isNaN(endMs)) {
    return null;
  }

  return Math.max(0, (endMs - startMs) / 1000);
}

export function formatLocalDateInput(date: Date): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function buildDateRangePreset(
  preset: Exclude<DateRangePreset, 'CUSTOM'>,
  referenceDate: Date = new Date()
): { from: string; to: string } {
  if (preset === 'ALL') {
    return { from: '', to: '' };
  }

  const end = new Date(
    referenceDate.getFullYear(),
    referenceDate.getMonth(),
    referenceDate.getDate()
  );
  const start = new Date(end);

  if (preset === 'LAST_7_DAYS') {
    start.setDate(start.getDate() - 6);
  } else if (preset === 'LAST_30_DAYS') {
    start.setDate(start.getDate() - 29);
  }

  return {
    from: formatLocalDateInput(start),
    to: formatLocalDateInput(end),
  };
}

export function calculatePercentage(part: number, total: number): number {
  if (!total || total <= 0 || !part || part <= 0) {
    return 0;
  }
  return Math.round((part / total) * 100);
}
