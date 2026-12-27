import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { AuthService } from '../core/auth/auth.service';
import { UserRole } from '../core/auth/auth.models';
import { Navbar } from './navbar';

function createAuthServiceMock(options: {
  authenticated: boolean;
  role: UserRole | null;
  displayName?: string;
  username?: string;
}) {
  const isAuthenticated = signal(options.authenticated);
  const isAdmin = signal(options.role === 'ADMIN');
  const isClient = signal(options.role === 'CLIENT');
  const displayName = signal(options.displayName ?? '');
  const username = signal(options.username ?? '');
  const userInitials = signal(options.displayName ? options.displayName.slice(0, 2).toUpperCase() : 'U');
  const primaryRole = signal<UserRole | null>(options.role);

  return {
    isAuthenticated: isAuthenticated.asReadonly(),
    isAdmin: isAdmin.asReadonly(),
    isClient: isClient.asReadonly(),
    displayName: displayName.asReadonly(),
    username: username.asReadonly(),
    userInitials: userInitials.asReadonly(),
    primaryRole: primaryRole.asReadonly(),
    getDefaultRouteForUser: () =>
      !options.authenticated
        ? '/login'
        : options.role === 'ADMIN'
          ? '/admin/customers'
          : '/client/accounts',
    logout: vi.fn().mockResolvedValue(undefined),
  };
}

describe('Navbar', () => {
  async function createNavbar(authMock: ReturnType<typeof createAuthServiceMock>) {
    await TestBed.configureTestingModule({
      imports: [Navbar],
      providers: [provideRouter([]), { provide: AuthService, useValue: authMock }],
    }).compileComponents();

    const fixture: ComponentFixture<Navbar> = TestBed.createComponent(Navbar);
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, component: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }

  it('shows Login button and hides protected links when unauthenticated', async () => {
    const { el } = await createNavbar(
      createAuthServiceMock({ authenticated: false, role: null })
    );

    expect(el.textContent).toContain('Login');
    expect(el.textContent).not.toContain('Logout');
    expect(el.textContent).not.toContain('Customers');
    expect(el.textContent).not.toContain('Dashboard');
    expect(el.textContent).not.toContain('My Accounts');
    expect(el.textContent).not.toContain('Telegram');
  });

  it('shows only CLIENT navigation, username, and Logout for a CLIENT user', async () => {
    const { el } = await createNavbar(
      createAuthServiceMock({
        authenticated: true,
        role: 'CLIENT',
        displayName: 'Sara Benali',
        username: 'sara',
      })
    );

    expect(el.textContent).toContain('My Accounts');
    expect(el.textContent).toContain('My Credits');
    expect(el.textContent).toContain('Telegram');
    expect(el.textContent).not.toContain('AI Assistant');
    expect(el.textContent).not.toContain('Customers');
    expect(el.textContent).not.toContain('Dashboard');
    expect(el.textContent).toContain('Sara Benali');
    expect(el.textContent).toContain('CLIENT');
    expect(el.textContent).toContain('Logout');
  });

  it('shows only ADMIN navigation (including AI Assistant), username, and Logout for an ADMIN user', async () => {
    const { el } = await createNavbar(
      createAuthServiceMock({
        authenticated: true,
        role: 'ADMIN',
        displayName: 'Omar Admin',
        username: 'admin',
      })
    );

    expect(el.textContent).toContain('Dashboard');
    expect(el.textContent).toContain('Customers');
    expect(el.textContent).toContain('Accounts');
    expect(el.textContent).toContain('Credits');
    expect(el.textContent).toContain('AI Assistant');
    expect(el.textContent).not.toContain('My Accounts');
    expect(el.textContent).not.toContain('Telegram');
    expect(el.textContent).toContain('Omar Admin');
    expect(el.textContent).toContain('ADMIN');
    expect(el.textContent).toContain('Logout');
  });
});
