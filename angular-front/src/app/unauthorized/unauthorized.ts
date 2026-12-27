import { Component, inject } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from '../core/auth/auth.service';

@Component({
  imports: [],
  selector: 'app-unauthorized',
  styleUrl: './unauthorized.css',
  templateUrl: './unauthorized.html',
})
export class Unauthorized {
  readonly authService = inject(AuthService);
  private readonly router = inject(Router);

  goToAllowedSpace(): void {
    const target = this.authService.getDefaultRouteForUser();
    if (target === '/unauthorized') {
      void this.router.navigateByUrl('/login');
      return;
    }
    void this.router.navigateByUrl(target);
  }

  logout(): void {
    void this.authService.logout();
  }
}
