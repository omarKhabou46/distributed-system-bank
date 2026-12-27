import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  CreditChannel,
  CreditDashboardModel,
  CreditResponseModel,
  CreditStatus,
} from '../models/credit-model';
import { CreditsService } from '../services/credit/credits-service';
import { AdvisorDashboard } from './advisor-dashboard';

const SAMPLE_DASHBOARD: CreditDashboardModel = {
  totalRequests: 4,
  pendingCount: 1,
  acceptedCount: 2,
  rejectedCount: 1,
  processedCount: 3,
  averageProcessingDelaySeconds: 5400, // 1h 30m
  averageProcessingDelayMinutes: 90,
  totalRequestedAmount: 145000,
  angularCount: 2,
  telegramCount: 2,
  fromDate: null,
  toDate: null,
};

const SAMPLE_CREDITS: CreditResponseModel[] = [
  {
    id: 1,
    reference: 'CR-TG000001',
    customerEmail: 'client1@ebank.ma',
    amount: 30000,
    duration: 24,
    status: CreditStatus.PENDING,
    channel: CreditChannel.TELEGRAM,
    reasonOfCustomer: 'Car financing',
    reasonOfBank: null,
    createdAt: '2026-12-27T09:00:00',
    decidedAt: null,
  },
  {
    id: 2,
    reference: 'CR-NG000002',
    customerEmail: 'client1@ebank.ma',
    amount: 50000,
    duration: 36,
    status: CreditStatus.ACCEPTED,
    channel: CreditChannel.ANGULAR,
    reasonOfCustomer: 'Home renovation',
    reasonOfBank: 'Stable income verified',
    createdAt: '2026-12-26T10:00:00',
    decidedAt: '2026-12-26T11:30:00',
  },
  {
    id: 3,
    reference: 'CR-TG000003',
    customerEmail: 'client2@ebank.ma',
    amount: 40000,
    duration: 12,
    status: CreditStatus.REJECTED,
    channel: CreditChannel.TELEGRAM,
    reasonOfCustomer: 'Equipment purchase',
    reasonOfBank: 'Debt ratio too high',
    createdAt: '2026-12-25T08:00:00',
    decidedAt: '2026-12-25T09:30:00',
  },
];

describe('AdvisorDashboard', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  async function setup(serviceMock: {
    getDashboard: ReturnType<typeof vi.fn>;
    getAllCredits: ReturnType<typeof vi.fn>;
    makeDecision: ReturnType<typeof vi.fn>;
  }) {
    await TestBed.configureTestingModule({
      imports: [AdvisorDashboard],
      providers: [{ provide: CreditsService, useValue: serviceMock }],
    }).compileComponents();

    const fixture: ComponentFixture<AdvisorDashboard> = TestBed.createComponent(AdvisorDashboard);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    return {
      fixture,
      component: fixture.componentInstance,
      el: fixture.nativeElement as HTMLElement,
    };
  }

  it('displays pending, accepted, rejected counts, average delay, and unified Angular/Telegram channels', async () => {
    const serviceMock = {
      getDashboard: vi.fn().mockReturnValue(of(SAMPLE_DASHBOARD)),
      getAllCredits: vi.fn().mockReturnValue(of(SAMPLE_CREDITS)),
      makeDecision: vi.fn(),
    };

    const { el } = await setup(serviceMock);

    expect(serviceMock.getDashboard).toHaveBeenCalledWith({ from: null, to: null });
    expect(serviceMock.getAllCredits).toHaveBeenCalledWith({ from: null, to: null });

    expect(el.querySelector('[data-testid="kpi-pending"]')?.textContent).toContain('1');
    expect(el.querySelector('[data-testid="kpi-accepted"]')?.textContent).toContain('2');
    expect(el.querySelector('[data-testid="kpi-rejected"]')?.textContent).toContain('1');
    expect(el.querySelector('[data-testid="kpi-avg-delay"]')?.textContent).toContain('1h 30m');
    expect(el.querySelector('[data-testid="kpi-avg-delay"]')?.textContent).toContain(
      'Across 3 processed requests'
    );

    const channelCard = el.querySelector('[data-testid="channel-consolidation"]')?.textContent ?? '';
    expect(channelCard).toContain('Angular Web');
    expect(channelCard).toContain('Telegram (MCP)');
    expect(channelCard).toContain('4 total');

    expect(el.textContent).toContain('CR-TG000001');
    expect(el.textContent).toContain('CR-NG000002');
    expect(el.textContent).toContain('Stable income verified');
  });

  it('queries backend with submission date period filter and validates invalid date ranges', async () => {
    const serviceMock = {
      getDashboard: vi.fn().mockReturnValue(of(SAMPLE_DASHBOARD)),
      getAllCredits: vi.fn().mockReturnValue(of(SAMPLE_CREDITS)),
      makeDecision: vi.fn(),
    };

    const { fixture, component, el } = await setup(serviceMock);

    // Invalid range: from > to should block request and show validation message
    component.fromDate.set('2026-12-27');
    component.toDate.set('2026-12-20');
    component.applyCustomPeriod();
    fixture.detectChanges();

    expect(serviceMock.getDashboard).toHaveBeenCalledTimes(1);
    expect(component.dateValidationError()).toContain('Start date must be on or before');
    expect(el.textContent).toContain('Start date must be on or before');

    // Valid range should trigger both dashboard and credits API calls
    component.fromDate.set('2026-12-20');
    component.toDate.set('2026-12-27');
    component.applyCustomPeriod();
    fixture.detectChanges();

    expect(serviceMock.getDashboard).toHaveBeenLastCalledWith({
      from: '2026-12-20',
      to: '2026-12-27',
    });
    expect(serviceMock.getAllCredits).toHaveBeenLastCalledWith({
      from: '2026-12-20',
      to: '2026-12-27',
    });
  });

  it('processes a pending Telegram request and refreshes dashboard KPIs immediately', async () => {
    const updatedDashboard: CreditDashboardModel = {
      ...SAMPLE_DASHBOARD,
      pendingCount: 0,
      acceptedCount: 3,
      processedCount: 4,
      averageProcessingDelaySeconds: 3600,
      averageProcessingDelayMinutes: 60,
    };

    const serviceMock = {
      getDashboard: vi
        .fn()
        .mockReturnValueOnce(of(SAMPLE_DASHBOARD))
        .mockReturnValueOnce(of(updatedDashboard)),
      getAllCredits: vi
        .fn()
        .mockReturnValueOnce(of(SAMPLE_CREDITS))
        .mockReturnValueOnce(
          of(
            SAMPLE_CREDITS.map((c) =>
              c.reference === 'CR-TG000001'
                ? {
                    ...c,
                    status: CreditStatus.ACCEPTED,
                    reasonOfBank: 'Approved after review',
                    decidedAt: '2026-12-27T09:30:00',
                  }
                : c
            )
          )
        ),
      makeDecision: vi.fn().mockReturnValue(
        of({
          ...SAMPLE_CREDITS[0],
          status: CreditStatus.ACCEPTED,
          reasonOfBank: 'Approved after review',
        })
      ),
    };

    const { fixture, component, el } = await setup(serviceMock);

    // Already decided requests cannot open the decision modal
    component.openDecisionModal(SAMPLE_CREDITS[1], 'reject');
    expect(component.decisionCredit()).toBeNull();

    // Pending Telegram request can be accepted
    component.openDecisionModal(SAMPLE_CREDITS[0], 'accept');
    fixture.detectChanges();
    expect(component.decisionCredit()?.reference).toBe('CR-TG000001');

    component.decisionForm.setValue({ reason: 'Approved after review' });
    component.confirmDecision();
    fixture.detectChanges();

    expect(serviceMock.makeDecision).toHaveBeenCalledWith('CR-TG000001', {
      status: CreditStatus.ACCEPTED,
      reason: 'Approved after review',
    });
    expect(serviceMock.getDashboard).toHaveBeenCalledTimes(2);
    expect(el.querySelector('[data-testid="kpi-pending"]')?.textContent).toContain('0');
    expect(el.querySelector('[data-testid="kpi-accepted"]')?.textContent).toContain('3');
    expect(el.querySelector('[data-testid="kpi-avg-delay"]')?.textContent).toContain('1h');
  });

  it('shows access denied alert when API returns 403 Forbidden', async () => {
    const serviceMock = {
      getDashboard: vi.fn().mockReturnValue(throwError(() => ({ status: 403 }))),
      getAllCredits: vi.fn().mockReturnValue(throwError(() => ({ status: 403 }))),
      makeDecision: vi.fn(),
    };

    const { el } = await setup(serviceMock);

    expect(el.textContent).toContain('Access denied');
  });
});
