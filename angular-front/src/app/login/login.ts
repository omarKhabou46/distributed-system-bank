import { Component, effect, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../core/auth/auth.service';
import { environment } from '../../environments/environment';

@Component({
  imports: [],
  selector: 'app-login',
  styleUrl: './login.css',
  templateUrl: './login.html',
})
export class Login implements OnInit {
  private readonly authService = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly realm = environment.keycloak.realm;
  readonly isRedirecting = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);
  readonly sessionExpired = signal<boolean>(false);
  readonly returnUrl = signal<string | null>(null);

  constructor() {
    effect(() => {
      if (this.authService.isAuthenticated()) {
        const target = this.getSafeReturnUrl() ?? this.authService.getDefaultRouteForUser();
        void this.router.navigateByUrl(target, { replaceUrl: true });
      }
    });
  }

  ngOnInit(): void {
    const params = this.route.snapshot.queryParamMap;
    this.returnUrl.set(params.get('returnUrl'));
    this.sessionExpired.set(params.get('reason') === 'session_expired');

    const authError = this.authService.authError();
    if (authError) {
      this.errorMessage.set(authError);
    }
  }

  async signInWithKeycloak(): Promise<void> {
    if (this.isRedirecting()) {
      return;
    }

    this.isRedirecting.set(true);
    this.errorMessage.set(null);

    try {
      await this.authService.login(this.getSafeReturnUrl() ?? undefined);
    } catch (error) {
      console.error('Keycloak login redirect failed:', error);
      this.errorMessage.set(
        'Unable to connect to the Keycloak authentication server. Please verify it is running and try again.'
      );
      this.isRedirecting.set(false);
    }
  }

  private getSafeReturnUrl(): string | null {
    const raw = this.returnUrl();
    if (!raw || !raw.startsWith('/') || raw.startsWith('//') || raw.startsWith('/login')) {
      return null;
    }
    return raw;
  }
}
