import { Component, inject } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { TelegramLinkCard } from '../telegram-link-card/telegram-link-card';

@Component({
  selector: 'app-telegram-page',
  imports: [TelegramLinkCard],
  templateUrl: './telegram-page.html',
  styleUrl: './telegram-page.css',
})
export class TelegramPage {
  private readonly authService = inject(AuthService);
  readonly displayName = this.authService.displayName;
}
