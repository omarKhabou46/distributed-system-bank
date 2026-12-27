import { DatePipe } from '@angular/common';
import { Component, computed, DestroyRef, inject, input, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import {
  TelegramLinkResponse,
  TelegramLinkStatusResponse,
  TelegramServiceError,
} from '../../models/telegram-model';
import { TelegramService } from '../../services/telegram/telegram-service';

@Component({
  selector: 'app-telegram-link-card',
  imports: [DatePipe, RouterLink],
  templateUrl: './telegram-link-card.html',
  styleUrl: './telegram-link-card.css',
})
export class TelegramLinkCard implements OnInit {
  private readonly telegramService = inject(TelegramService);
  private readonly destroyRef = inject(DestroyRef);

  /**
   * Compact mode is used when embedding the card inside another client view
   * such as `/client/accounts`, offering a shortcut to `/client/telegram`.
   */
  readonly compact = input<boolean>(false);

  readonly status = signal<TelegramLinkStatusResponse | null>(null);
  readonly isLoadingStatus = signal<boolean>(true);
  readonly isGeneratingLink = signal<boolean>(false);
  readonly isUnlinking = signal<boolean>(false);
  readonly statusError = signal<string | null>(null);
  readonly actionError = signal<string | null>(null);
  readonly pendingLink = signal<TelegramLinkResponse | null>(null);
  readonly popupBlocked = signal<boolean>(false);
  readonly awaitingVerificationNote = signal<boolean>(false);

  readonly isLinked = computed<boolean>(() => this.status()?.linked === true);
  readonly hasConfirmedStatus = computed<boolean>(() => this.status() !== null);

  readonly formattedExpiryDuration = computed<string | null>(() => {
    const seconds = this.pendingLink()?.expiresInSeconds ?? 0;
    if (seconds <= 0) {
      return null;
    }
    const minutes = Math.ceil(seconds / 60);
    return minutes === 1 ? '1 minute' : `${minutes} minutes`;
  });

  ngOnInit(): void {
    this.loadStatus();
  }

  loadStatus(fromUserRefresh = false): void {
    this.isLoadingStatus.set(true);
    this.statusError.set(null);
    if (!fromUserRefresh) {
      this.awaitingVerificationNote.set(false);
    }

    this.telegramService
      .getStatus()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (response) => {
          this.status.set(response);
          this.isLoadingStatus.set(false);

          if (response.linked) {
            this.pendingLink.set(null);
            this.popupBlocked.set(false);
            this.actionError.set(null);
            this.awaitingVerificationNote.set(false);
          } else if (fromUserRefresh && this.pendingLink() !== null) {
            this.awaitingVerificationNote.set(true);
          }
        },
        error: (err: unknown) => {
          this.statusError.set(
            this.extractErrorMessage(
              err,
              'Impossible de vérifier le statut de votre association Telegram.'
            )
          );
          this.isLoadingStatus.set(false);
        },
      });
  }

  linkTelegram(): void {
    if (this.isGeneratingLink() || this.isUnlinking()) {
      return;
    }

    this.isGeneratingLink.set(true);
    this.actionError.set(null);
    this.popupBlocked.set(false);
    this.awaitingVerificationNote.set(false);

    this.telegramService
      .generateLink()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (response) => {
          this.isGeneratingLink.set(false);
          // Never mark the account as linked locally; wait for backend confirmation via getStatus().
          this.pendingLink.set(response);

          const openedWindow = this.openTelegramLink(response.telegramLink);
          if (!openedWindow) {
            this.popupBlocked.set(true);
          }
        },
        error: (err: unknown) => {
          this.isGeneratingLink.set(false);
          this.actionError.set(
            this.extractErrorMessage(
              err,
              "Une erreur est survenue lors de la génération du lien d'association Telegram."
            )
          );
        },
      });
  }

  unlinkTelegram(): void {
    if (this.isUnlinking() || this.isGeneratingLink()) {
      return;
    }

    this.isUnlinking.set(true);
    this.actionError.set(null);

    this.telegramService
      .unlinkAccount()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.isUnlinking.set(false);
          this.pendingLink.set(null);
          this.popupBlocked.set(false);
          this.awaitingVerificationNote.set(false);
          // Re-verify confirmed state with backend
          this.loadStatus();
        },
        error: (err: unknown) => {
          this.isUnlinking.set(false);
          this.actionError.set(
            this.extractErrorMessage(
              err,
              'Une erreur est survenue lors de la dissociation du compte Telegram.'
            )
          );
        },
      });
  }

  reopenPendingLink(): void {
    const link = this.pendingLink()?.telegramLink;
    if (!link) {
      return;
    }
    const openedWindow = this.openTelegramLink(link);
    this.popupBlocked.set(!openedWindow);
  }

  dismissActionError(): void {
    this.actionError.set(null);
  }

  private openTelegramLink(url: string): Window | null {
    if (typeof window === 'undefined') {
      return null;
    }
    return window.open(url, '_blank', 'noopener,noreferrer');
  }

  private extractErrorMessage(err: unknown, fallback: string): string {
    if (err instanceof TelegramServiceError && err.message) {
      return err.message;
    }
    if (err instanceof Error && err.message) {
      return err.message;
    }
    return fallback;
  }
}
