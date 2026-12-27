import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it, vi } from 'vitest';
import Keycloak from 'keycloak-js';
import { KEYCLOAK_EVENT_SIGNAL, KeycloakEvent, KeycloakEventType } from 'keycloak-angular';
import { AuthService } from './auth.service';

function createMockKeycloak(overrides: Partial<Record<string, unknown>> = {}) {
  return {
    authenticated: false,
    token: 'mock-jwt-token',
    tokenParsed: undefined,
    realmAccess: undefined,
    login: vi.fn().mockResolvedValue(undefined),
    logout: vi.fn().mockResolvedValue(undefined),
    updateToken: vi.fn().mockResolvedValue(true),
    loadUserProfile: vi.fn().mockRejectedValue(new Error('profile disabled')),
    clearToken: vi.fn(),
    ...overrides,
  };
}

describe('AuthService', () => {
  it('extracts user info and CLIENT role from realm_access.roles', () => {
    const mockKeycloak = createMockKeycloak({
      authenticated: true,
      tokenParsed: {
        sub: 'user-1',
        preferred_username: 'alice',
        email: 'alice@ebank.ma',
        given_name: 'Alice',
        family_name: 'Martin',
        realm_access: { roles: ['CLIENT', 'default-roles-bank-realm'] },
      },
    });
    const eventSignal = signal<KeycloakEvent>({ type: KeycloakEventType.Ready, args: true });

    TestBed.configureTestingModule({
      providers: [
        { provide: Keycloak, useValue: mockKeycloak },
        { provide: KEYCLOAK_EVENT_SIGNAL, useValue: eventSignal.asReadonly() },
      ],
    });

    const service = TestBed.inject(AuthService);

    expect(service.isAuthenticated()).toBe(true);
    expect(service.username()).toBe('alice');
    expect(service.displayName()).toBe('Alice Martin');
    expect(service.isClient()).toBe(true);
    expect(service.isAdmin()).toBe(false);
    expect(service.primaryRole()).toBe('CLIENT');
    expect(service.getDefaultRouteForUser()).toBe('/client/accounts');
  });

  it('identifies ADMIN role from realm_access.roles and routes to /admin/customers', () => {
    const mockKeycloak = createMockKeycloak({
      authenticated: true,
      tokenParsed: {
        sub: 'admin-1',
        preferred_username: 'admin.user',
        name: 'Admin User',
        realm_access: { roles: ['ADMIN'] },
      },
    });
    const eventSignal = signal<KeycloakEvent>({ type: KeycloakEventType.Ready, args: true });

    TestBed.configureTestingModule({
      providers: [
        { provide: Keycloak, useValue: mockKeycloak },
        { provide: KEYCLOAK_EVENT_SIGNAL, useValue: eventSignal.asReadonly() },
      ],
    });

    const service = TestBed.inject(AuthService);

    expect(service.isAdmin()).toBe(true);
    expect(service.isClient()).toBe(false);
    expect(service.primaryRole()).toBe('ADMIN');
    expect(service.getDefaultRouteForUser()).toBe('/admin/customers');
  });

  it('delegates login and logout directly to Keycloak with /login logout redirect', async () => {
    const mockKeycloak = createMockKeycloak({ authenticated: true });
    const eventSignal = signal<KeycloakEvent>({ type: KeycloakEventType.Ready, args: true });

    TestBed.configureTestingModule({
      providers: [
        { provide: Keycloak, useValue: mockKeycloak },
        { provide: KEYCLOAK_EVENT_SIGNAL, useValue: eventSignal.asReadonly() },
      ],
    });

    const service = TestBed.inject(AuthService);

    await service.login('/client/credits');
    expect(mockKeycloak.login).toHaveBeenCalledWith({
      redirectUri: `${window.location.origin}/client/credits`,
    });

    await service.logout();
    expect(service.isAuthenticated()).toBe(false);
    expect(mockKeycloak.logout).toHaveBeenCalledWith({
      redirectUri: `${window.location.origin}/login`,
    });
  });

  it('refreshes and returns the access token via getValidToken', async () => {
    const mockKeycloak = createMockKeycloak({
      authenticated: true,
      token: 'fresh-access-token',
    });

    TestBed.configureTestingModule({
      providers: [{ provide: Keycloak, useValue: mockKeycloak }],
    });

    const service = TestBed.inject(AuthService);
    const token = await service.getValidToken();

    expect(mockKeycloak.updateToken).toHaveBeenCalledWith(30);
    expect(token).toBe('fresh-access-token');
  });
});
