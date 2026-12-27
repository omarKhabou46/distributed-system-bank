import { describe, expect, it } from 'vitest';
import { CreditChannel, CreditStatus } from '../models/credit-model';
import {
  buildDateRangePreset,
  calculatePercentage,
  computeRequestDelaySeconds,
  formatLocalDateInput,
  formatProcessingDelay,
  normalizeCreditChannel,
  normalizeCreditStatus,
} from './credit-metrics.utils';

describe('credit-metrics.utils', () => {
  describe('formatProcessingDelay', () => {
    it('returns em dash for null, undefined, NaN, or negative durations', () => {
      expect(formatProcessingDelay(null)).toBe('—');
      expect(formatProcessingDelay(undefined)).toBe('—');
      expect(formatProcessingDelay(Number.NaN)).toBe('—');
      expect(formatProcessingDelay(-5)).toBe('—');
    });

    it('formats sub-minute, minute, hour, and day durations cleanly', () => {
      expect(formatProcessingDelay(0)).toBe('0s');
      expect(formatProcessingDelay(0.4)).toBe('< 1s');
      expect(formatProcessingDelay(42)).toBe('42s');
      expect(formatProcessingDelay(120)).toBe('2m');
      expect(formatProcessingDelay(155)).toBe('2m 35s');
      expect(formatProcessingDelay(7200)).toBe('2h');
      expect(formatProcessingDelay(5400)).toBe('1h 30m');
      expect(formatProcessingDelay(86400)).toBe('1d');
      expect(formatProcessingDelay(97200)).toBe('1d 3h');
    });
  });

  describe('computeRequestDelaySeconds', () => {
    it('computes exact seconds between submission and decision timestamps', () => {
      expect(
        computeRequestDelaySeconds('2026-12-27T10:00:00', '2026-12-27T10:15:30')
      ).toBe(930);
    });

    it('returns null when either timestamp is missing or invalid', () => {
      expect(computeRequestDelaySeconds('2026-12-27T10:00:00', null)).toBeNull();
      expect(computeRequestDelaySeconds(null, '2026-12-27T10:15:30')).toBeNull();
      expect(computeRequestDelaySeconds('invalid', '2026-12-27T10:15:30')).toBeNull();
    });
  });

  describe('buildDateRangePreset', () => {
    const refDate = new Date(2026, 11, 27, 14, 30, 0); // 2026-12-27 local

    it('builds empty range for ALL', () => {
      expect(buildDateRangePreset('ALL', refDate)).toEqual({ from: '', to: '' });
    });

    it('builds single-day range for TODAY', () => {
      expect(buildDateRangePreset('TODAY', refDate)).toEqual({
        from: '2026-12-27',
        to: '2026-12-27',
      });
    });

    it('builds inclusive 7-day range for LAST_7_DAYS', () => {
      expect(buildDateRangePreset('LAST_7_DAYS', refDate)).toEqual({
        from: '2026-12-21',
        to: '2026-12-27',
      });
    });

    it('builds inclusive 30-day range for LAST_30_DAYS', () => {
      expect(buildDateRangePreset('LAST_30_DAYS', refDate)).toEqual({
        from: '2026-11-28',
        to: '2026-12-27',
      });
    });

    it('formats local date inputs as YYYY-MM-DD', () => {
      expect(formatLocalDateInput(new Date(2026, 0, 5))).toBe('2026-01-05');
    });
  });

  describe('normalization and percentage helpers', () => {
    it('normalizes status and channel strings safely', () => {
      expect(normalizeCreditStatus('APPROVED')).toBe(CreditStatus.ACCEPTED);
      expect(normalizeCreditStatus('refused')).toBe(CreditStatus.REJECTED);
      expect(normalizeCreditStatus(undefined)).toBe(CreditStatus.PENDING);

      expect(normalizeCreditChannel('telegram')).toBe(CreditChannel.TELEGRAM);
      expect(normalizeCreditChannel('ANGULAR')).toBe(CreditChannel.ANGULAR);
      expect(normalizeCreditChannel(undefined)).toBe(CreditChannel.ANGULAR);
    });

    it('calculates rounded percentages safely when total is zero', () => {
      expect(calculatePercentage(0, 0)).toBe(0);
      expect(calculatePercentage(1, 4)).toBe(25);
      expect(calculatePercentage(2, 3)).toBe(67);
    });
  });
});
