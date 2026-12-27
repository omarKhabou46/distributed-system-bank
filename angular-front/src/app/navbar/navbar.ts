import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { AuthService } from '../core/auth/auth.service';

@Component({
  imports: [RouterLink, RouterLinkActive],
  selector: 'app-navbar',
  styleUrl: './navbar.css',
  templateUrl: './navbar.html',
})
export class Navbar {
  private readonly authService = inject(AuthService);

  readonly isAuthenticated = this.authService.isAuthenticated;
  readonly isAdmin = this.authService.isAdmin;
  readonly isClient = this.authService.isClient;
  readonly displayName = this.authService.displayName;
  readonly username = this.authService.username;
  readonly userInitials = this.authService.userInitials;
  readonly primaryRole = this.authService.primaryRole;
  readonly isLoggingOut = signal<boolean>(false);

  readonly homeRoute = computed(() => this.authService.getDefaultRouteForUser());

  async logout(): Promise<void> {
    if (this.isLoggingOut()) {
      return;
    }
    this.isLoggingOut.set(true);
    try {
      await this.authService.logout();
    } catch (error) {
      console.error('Logout failed:', error);
      this.isLoggingOut.set(false);
    }
  }
}
