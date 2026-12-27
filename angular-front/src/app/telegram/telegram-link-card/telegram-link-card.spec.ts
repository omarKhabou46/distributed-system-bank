import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  TelegramLinkResponse,
  TelegramLinkStatusResponse,
  TelegramServiceError,
} from '../../models/telegram-model';
import { TelegramService } from '../../services/telegram/telegram-service';
import { TelegramLinkCard } from './telegram-link-card';

describe('TelegramLinkCard', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  async function setup(serviceMock: {
    getStatus: ReturnType<typeof vi.fn>;
    generateLink: ReturnType<typeof vi.fn>;
    unlinkAccount: ReturnType<typeof vi.fn>;
  }) {
    await TestBed.configureTestingModule({
      imports: [TelegramLinkCard],
      providers: [provideRouter([]), { provide: TelegramService, useValue: serviceMock }],
    }).compileComponents();

    const fixture: ComponentFixture<TelegramLinkCard> = TestBed.createComponent(TelegramLinkCard);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    return {
      fixture,
      component: fixture.componentInstance,
      el: fixture.nativeElement as HTMLElement,
    };
  }

  it('displays "Aucun compte Telegram associé" on load when backend returns linked=false', async () => {
    const serviceMock = {
      getStatus: vi
        .fn()
        .mockReturnValue(
          of<TelegramLinkStatusResponse>({ linked: false, customerEmail: null, linkedAt: null })
        ),
      generateLink: vi.fn(),
      unlinkAccount: vi.fn(),
    };

    const { el } = await setup(serviceMock);

    expect(serviceMock.getStatus).toHaveBeenCalledTimes(1);
    expect(el.textContent).toContain('Associer mon compte Telegram');
    expect(el.textContent).toContain('Aucun compte Telegram associé');
    expect(el.textContent).toContain('Associer Telegram');
  });

  it('displays "Compte Telegram associé" and customerEmail when backend confirms linked=true', async () => {
    const serviceMock = {
      getStatus: vi.fn().mockReturnValue(
        of<TelegramLinkStatusResponse>({
          linked: true,
          customerEmail: 'sara@ebank.ma',
          linkedAt: '2026-12-27T14:00:00Z',
        })
      ),
      generateLink: vi.fn(),
      unlinkAccount: vi.fn(),
    };

    const { el } = await setup(serviceMock);

    expect(el.textContent).toContain('Compte Telegram associé');
    expect(el.textContent).toContain('sara@ebank.ma');
    expect(el.textContent).toContain('Dissocier Telegram');
  });

  it('opens telegramLink with window.open and does NOT mark linked until backend confirms', async () => {
    const linkSubject = new Subject<TelegramLinkResponse>();
    const serviceMock = {
      getStatus: vi
        .fn()
        .mockReturnValueOnce(
          of<TelegramLinkStatusResponse>({ linked: false, customerEmail: null, linkedAt: null })
        )
        .mockReturnValueOnce(
          of<TelegramLinkStatusResponse>({
            linked: true,
            customerEmail: 'omar@ebank.ma',
            linkedAt: '2026-12-27T15:00:00Z',
          })
        ),
      generateLink: vi.fn().mockReturnValue(linkSubject.asObservable()),
      unlinkAccount: vi.fn(),
    };

    const openSpy = vi.spyOn(window, 'open').mockReturnValue({} as Window);
    const { fixture, component, el } = await setup(serviceMock);

    component.linkTelegram();
    fixture.detectChanges();
    expect(component.isGeneratingLink()).toBe(true);
    expect(el.textContent).toContain('Génération du lien...');

    linkSubject.next({
      telegramLink: 'https://t.me/bank_moy_agent_bot?start=SERVER_TOKEN_99',
      expiresAt: '2026-12-27T15:15:00Z',
      expiresInSeconds: 300,
    });
    linkSubject.complete();
    fixture.detectChanges();

    expect(openSpy).toHaveBeenCalledWith(
      'https://t.me/bank_moy_agent_bot?start=SERVER_TOKEN_99',
      '_blank',
      'noopener,noreferrer'
    );
    // Still NOT linked before backend confirmation
    expect(component.isLinked()).toBe(false);
    expect(el.textContent).toContain('Aucun compte Telegram associé');
    expect(el.textContent).toContain("Finalisez l'association dans Telegram");
    expect(el.textContent).toContain('5 minutes');

    // Once user refreshes and backend confirms linked=true:
    component.loadStatus(true);
    fixture.detectChanges();

    expect(component.isLinked()).toBe(true);
    expect(component.pendingLink()).toBeNull();
    expect(el.textContent).toContain('Compte Telegram associé');
    expect(el.textContent).toContain('omar@ebank.ma');
  });

  it('unlinks the account and re-checks backend status', async () => {
    const serviceMock = {
      getStatus: vi
        .fn()
        .mockReturnValueOnce(
          of<TelegramLinkStatusResponse>({
            linked: true,
            customerEmail: 'sara@ebank.ma',
            linkedAt: '2026-12-27T14:00:00Z',
          })
        )
        .mockReturnValueOnce(
          of<TelegramLinkStatusResponse>({ linked: false, customerEmail: null, linkedAt: null })
        ),
      generateLink: vi.fn(),
      unlinkAccount: vi.fn().mockReturnValue(of(void 0)),
    };

    const { fixture, component, el } = await setup(serviceMock);
    expect(component.isLinked()).toBe(true);

    component.unlinkTelegram();
    fixture.detectChanges();

    expect(serviceMock.unlinkAccount).toHaveBeenCalledTimes(1);
    expect(serviceMock.getStatus).toHaveBeenCalledTimes(2);
    expect(component.isLinked()).toBe(false);
    expect(el.textContent).toContain('Aucun compte Telegram associé');
  });

  it('shows an error alert when link generation fails', async () => {
    const serviceMock = {
      getStatus: vi
        .fn()
        .mockReturnValue(
          of<TelegramLinkStatusResponse>({ linked: false, customerEmail: null, linkedAt: null })
        ),
      generateLink: vi
        .fn()
        .mockReturnValue(
          throwError(() => new TelegramServiceError('Service Telegram indisponible', 503))
        ),
      unlinkAccount: vi.fn(),
    };

    const { fixture, component, el } = await setup(serviceMock);

    component.linkTelegram();
    fixture.detectChanges();

    expect(component.isGeneratingLink()).toBe(false);
    expect(component.actionError()).toBe('Service Telegram indisponible');
    expect(el.textContent).toContain('Service Telegram indisponible');
  });
});
