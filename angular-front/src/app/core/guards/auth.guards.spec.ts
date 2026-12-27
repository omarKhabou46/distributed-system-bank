import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  provideRouter,
  Router,
  RouterStateSnapshot,
  UrlTree,
} from '@angular/router';
import { describe, expect, it } from 'vitest';
import { AuthService } from '../auth/auth.service';
import { USER_ROLES } from '../auth/auth.models';
import { authGuard, guestGuard, homeRedirectGuard } from './auth.guard';
import { roleGuard } from './role.guard';

function setupAuthMock(config: { authenticated: boolean; roles: string[] }) {
  const authMock = {
    isAuthenticated: () => config.authenticated,
    hasAnyRole: (required: readonly string[]) =>
      required.some((role) => config.roles.includes(role)),
    getDefaultRouteForUser: () => {
      if (!config.authenticated) return '/login';
      if (config.roles.includes(USER_ROLES.ADMIN)) return '/admin/customers';
      if (config.roles.includes(USER_ROLES.CLIENT)) return '/client/accounts';
      return '/unauthorized';
    },
  };

  TestBed.configureTestingModule({
    providers: [provideRouter([]), { provide: AuthService, useValue: authMock }],
  });

  return TestBed.inject(Router);
}

describe('Route Guards (authGuard & roleGuard)', () => {
  it('redirects unauthenticated users from protected route to /login with returnUrl', () => {
    const router = setupAuthMock({ authenticated: false, roles: [] });
    const route = new ActivatedRouteSnapshot();
    const state = { url: '/client/accounts' } as RouterStateSnapshot;

    const result = TestBed.runInInjectionContext(() => authGuard(route, state));

    expect(result instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(result as UrlTree)).toBe('/login?returnUrl=%2Fclient%2Faccounts');
  });

  it('allows authenticated ADMIN into /admin routes and blocks CLIENT with /unauthorized', () => {
    const adminRouter = setupAuthMock({ authenticated: true, roles: [USER_ROLES.ADMIN] });
    const route = { data: { roles: [USER_ROLES.ADMIN] }, parent: null } as unknown as ActivatedRouteSnapshot;
    const state = { url: '/admin/customers' } as RouterStateSnapshot;

    const adminResult = TestBed.runInInjectionContext(() => roleGuard(route, state));
    expect(adminResult).toBe(true);
    expect(adminRouter).toBeTruthy();

    TestBed.resetTestingModule();

    const clientRouter = setupAuthMock({ authenticated: true, roles: [USER_ROLES.CLIENT] });
    const clientResult = TestBed.runInInjectionContext(() => roleGuard(route, state));
    expect(clientResult instanceof UrlTree).toBe(true);
    expect(clientRouter.serializeUrl(clientResult as UrlTree)).toBe('/unauthorized');
  });

  it('blocks CLIENT from AI Assistant (/admin/botUi) and redirects to /unauthorized', () => {
    const router = setupAuthMock({ authenticated: true, roles: [USER_ROLES.CLIENT] });
    const route = { data: { roles: [USER_ROLES.ADMIN] }, parent: null } as unknown as ActivatedRouteSnapshot;
    const state = { url: '/admin/botUi' } as RouterStateSnapshot;

    const result = TestBed.runInInjectionContext(() => roleGuard(route, state));
    expect(result instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(result as UrlTree)).toBe('/unauthorized');
  });

  it('blocks CLIENT from Advisor Dashboard (/admin/dashboard) and allows ADMIN', () => {
    const clientRouter = setupAuthMock({ authenticated: true, roles: [USER_ROLES.CLIENT] });
    const route = { data: { roles: [USER_ROLES.ADMIN] }, parent: null } as unknown as ActivatedRouteSnapshot;
    const state = { url: '/admin/dashboard' } as RouterStateSnapshot;

    const clientResult = TestBed.runInInjectionContext(() => roleGuard(route, state));
    expect(clientResult instanceof UrlTree).toBe(true);
    expect(clientRouter.serializeUrl(clientResult as UrlTree)).toBe('/unauthorized');

    TestBed.resetTestingModule();

    const adminRouter = setupAuthMock({ authenticated: true, roles: [USER_ROLES.ADMIN] });
    const adminResult = TestBed.runInInjectionContext(() => roleGuard(route, state));
    expect(adminResult).toBe(true);
    expect(adminRouter).toBeTruthy();
  });

  it('blocks ADMIN from CLIENT-only routes and redirects to /unauthorized', () => {
    const router = setupAuthMock({ authenticated: true, roles: [USER_ROLES.ADMIN] });
    const route = { data: { roles: [USER_ROLES.CLIENT] }, parent: null } as unknown as ActivatedRouteSnapshot;
    const state = { url: '/client/accounts' } as RouterStateSnapshot;

    const result = TestBed.runInInjectionContext(() => roleGuard(route, state));
    expect(result instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(result as UrlTree)).toBe('/unauthorized');
  });

  it('redirects authenticated user away from /login via guestGuard', () => {
    const router = setupAuthMock({ authenticated: true, roles: [USER_ROLES.CLIENT] });
    const route = {
      queryParamMap: { get: () => null },
    } as unknown as ActivatedRouteSnapshot;
    const state = { url: '/login' } as RouterStateSnapshot;

    const result = TestBed.runInInjectionContext(() => guestGuard(route, state));
    expect(result instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(result as UrlTree)).toBe('/client/accounts');
  });

  it('redirects root path based on authentication and role via homeRedirectGuard', () => {
    const router = setupAuthMock({ authenticated: true, roles: [USER_ROLES.ADMIN] });
    const route = new ActivatedRouteSnapshot();
    const state = { url: '/' } as RouterStateSnapshot;

    const result = TestBed.runInInjectionContext(() => homeRedirectGuard(route, state));
    expect(result instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(result as UrlTree)).toBe('/admin/customers');
  });
});
