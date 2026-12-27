import { computed, effect, inject, Service, signal } from '@angular/core';
import Keycloak, { KeycloakProfile, KeycloakTokenParsed } from 'keycloak-js';
import { KEYCLOAK_EVENT_SIGNAL, KeycloakEventType } from 'keycloak-angular';
import { AuthUser, USER_ROLES, UserRole } from './auth.models';

@Service()
export class AuthService {
  private readonly keycloak = inject(Keycloak, { optional: true });
  private readonly keycloakEventSignal = inject(KEYCLOAK_EVENT_SIGNAL, { optional: true });

  private readonly _isAuthenticated = signal<boolean>(false);
  private readonly _isInitialized = signal<boolean>(false);
  private readonly _user = signal<AuthUser | null>(null);
  private readonly _authError = signal<string | null>(null);

  readonly isAuthenticated = this._isAuthenticated.asReadonly();
  readonly isInitialized = this._isInitialized.asReadonly();
  readonly user = this._user.asReadonly();
  readonly authError = this._authError.asReadonly();

  readonly roles = computed<string[]>(() => this._user()?.roles ?? []);
  readonly isAdmin = computed<boolean>(() => this.roles().includes(USER_ROLES.ADMIN));
  readonly isClient = computed<boolean>(() => this.roles().includes(USER_ROLES.CLIENT));
  readonly primaryRole = computed<UserRole | null>(() => {
    if (this.isAdmin()) return USER_ROLES.ADMIN;
    if (this.isClient()) return USER_ROLES.CLIENT;
    return null;
  });

  readonly username = computed<string>(() => this._user()?.username ?? '');
  readonly displayName = computed<string>(
    () => this._user()?.fullName || this._user()?.username || ''
  );

  readonly userInitials = computed<string>(() => {
    const name = this.displayName().trim();
    if (!name) return 'U';
    const parts = name.split(/\s+/);
    if (parts.length >= 2) {
      return (parts[0][0] + parts[1][0]).toUpperCase();
    }
    return name.slice(0, 2).toUpperCase();
  });

  constructor() {
    this.syncAuthState();

    if (this.keycloakEventSignal) {
      effect(() => {
        const event = this.keycloakEventSignal!();

        switch (event.type) {
          case KeycloakEventType.Ready:
            this._isInitialized.set(true);
            this._authError.set(null);
            this.syncAuthState();
            break;
          case KeycloakEventType.AuthSuccess:
          case KeycloakEventType.AuthRefreshSuccess:
            this._authError.set(null);
            this.syncAuthState();
            break;
          case KeycloakEventType.AuthLogout:
            this.clearLocalState();
            break;
          case KeycloakEventType.AuthError:
          case KeycloakEventType.AuthRefreshError:
            this._authError.set('Authentication session could not be verified.');
            this.clearLocalState();
            break;
          default:
            break;
        }
      });
    }
  }

  /**
   * Redirects the user directly to Keycloak login (Standard Flow + PKCE S256).
   */
  async login(redirectPath?: string): Promise<void> {
    if (!this.keycloak) {
      throw new Error('Keycloak client is not configured.');
    }

    const origin = this.getOrigin();
    const safePath = this.normalizeRedirectPath(redirectPath);
    const redirectUri = safePath ? `${origin}${safePath}` : `${origin}/`;

    await this.keycloak.login({ redirectUri });
  }

  /**
   * Logs the user out from Keycloak and redirects back to the Login page.
   */
  async logout(): Promise<void> {
    this.clearLocalState();

    if (!this.keycloak) {
      return;
    }

    const redirectUri = `${this.getOrigin()}/login`;
    await this.keycloak.logout({ redirectUri });
  }

  /**
   * Ensures the access token is valid (refreshes when expiring soon) and returns it.
   */
  async getValidToken(minValiditySeconds = 30): Promise<string | null> {
    if (!this.keycloak || !this.keycloak.authenticated) {
      return null;
    }

    try {
      await this.keycloak.updateToken(minValiditySeconds);
      return this.keycloak.token ?? null;
    } catch {
      this.clearLocalState();
      return null;
    }
  }

  /**
   * Checks whether the authenticated user holds a specific realm role from `realm_access.roles`.
   */
  hasRole(role: string): boolean {
    const roles = this.roles().length > 0 ? this.roles() : this.getRealmRoles();
    return roles.includes(role);
  }

  /**
   * Checks whether the authenticated user holds at least one of the required realm roles.
   */
  hasAnyRole(requiredRoles: readonly string[]): boolean {
    if (requiredRoles.length === 0) {
      return true;
    }
    const roles = this.roles().length > 0 ? this.roles() : this.getRealmRoles();
    return requiredRoles.some((required) => roles.includes(required));
  }

  /**
   * Resolves the landing route for the currently authenticated user based on their role.
   */
  getDefaultRouteForUser(): string {
    if (!this.isAuthenticated()) {
      return '/login';
    }
    if (this.isAdmin()) {
      return '/admin/customers';
    }
    if (this.isClient()) {
      return '/client/accounts';
    }
    return '/unauthorized';
  }

  /**
   * Clears local client authentication state (e.g., on 401 token invalidation).
   */
  clearSession(): void {
    try {
      this.keycloak?.clearToken();
    } catch {
      // Ignore adapter errors when clearing an already empty session
    }
    this.clearLocalState();
  }

  private syncAuthState(): void {
    const authenticated = Boolean(this.keycloak?.authenticated);
    this._isAuthenticated.set(authenticated);

    if (!authenticated || !this.keycloak) {
      this._user.set(null);
      return;
    }

    const userFromToken = this.buildUserFromToken(this.keycloak.tokenParsed);
    this._user.set(userFromToken);
    void this.enrichUserFromProfile();
  }

  private async enrichUserFromProfile(): Promise<void> {
    if (!this.keycloak?.authenticated) {
      return;
    }

    try {
      const profile: KeycloakProfile = await this.keycloak.loadUserProfile();
      this._user.update((current) => {
        if (!current) return current;
        const firstName = profile.firstName ?? current.firstName;
        const lastName = profile.lastName ?? current.lastName;
        const combinedName = `${firstName} ${lastName}`.trim();

        return {
          ...current,
          id: profile.id ?? current.id,
          username: profile.username ?? current.username,
          email: profile.email ?? current.email,
          firstName,
          lastName,
          fullName: combinedName || current.fullName || profile.username || current.username,
        };
      });
    } catch {
      // Fall back silently to JWT claims when Keycloak Account API profile fetch is unavailable
    }
  }

  private buildUserFromToken(tokenParsed?: KeycloakTokenParsed): AuthUser {
    const roles = this.getRealmRoles();
    const username = this.readStringClaim(tokenParsed, 'preferred_username');
    const email = this.readStringClaim(tokenParsed, 'email');
    const firstName = this.readStringClaim(tokenParsed, 'given_name');
    const lastName = this.readStringClaim(tokenParsed, 'family_name');
    const fullNameClaim = this.readStringClaim(tokenParsed, 'name');
    const combinedName = `${firstName} ${lastName}`.trim();

    return {
      id: tokenParsed?.sub ?? '',
      username,
      email,
      firstName,
      lastName,
      fullName: fullNameClaim || combinedName || username,
      roles,
    };
  }

  /**
   * Strictly reads roles from `realm_access.roles` in the Keycloak JWT.
   */
  private getRealmRoles(): string[] {
    const tokenRoles = this.keycloak?.tokenParsed?.realm_access?.roles;
    if (Array.isArray(tokenRoles)) {
      return tokenRoles;
    }
    const adapterRoles = this.keycloak?.realmAccess?.roles;
    return Array.isArray(adapterRoles) ? adapterRoles : [];
  }

  private readStringClaim(tokenParsed: KeycloakTokenParsed | undefined, key: string): string {
    const value = tokenParsed?.[key];
    return typeof value === 'string' ? value : '';
  }

  private clearLocalState(): void {
    this._isAuthenticated.set(false);
    this._user.set(null);
  }

  private getOrigin(): string {
    return typeof window !== 'undefined' ? window.location.origin : '';
  }

  private normalizeRedirectPath(path?: string): string | null {
    if (!path || !path.startsWith('/') || path.startsWith('//') || path.startsWith('/login')) {
      return null;
    }
    return path;
  }
}
