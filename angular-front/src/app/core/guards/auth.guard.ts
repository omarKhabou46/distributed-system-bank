import { inject } from '@angular/core';
import { CanActivateChildFn, CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../auth/auth.service';

export const authGuard: CanActivateFn = (_route, state) => {
  const authService = inject(AuthService);
  const router = inject(Router);

  if (authService.isAuthenticated()) {
    return true;
  }

  return router.createUrlTree(['/login'], {
    queryParams: state.url && state.url !== '/' ? { returnUrl: state.url } : undefined,
  });
};

export const authChildGuard: CanActivateChildFn = (childRoute, state) =>
  authGuard(childRoute, state);

/**
 * Prevents already-authenticated users from staying on /login and redirects
 * them directly to their role-specific landing page.
 */
export const guestGuard: CanActivateFn = (route) => {
  const authService = inject(AuthService);
  const router = inject(Router);

  if (!authService.isAuthenticated()) {
    return true;
  }

  const returnUrl = route.queryParamMap.get('returnUrl');
  if (
    returnUrl &&
    returnUrl.startsWith('/') &&
    !returnUrl.startsWith('//') &&
    !returnUrl.startsWith('/login')
  ) {
    return router.parseUrl(returnUrl);
  }

  return router.parseUrl(authService.getDefaultRouteForUser());
};

/**
 * Redirects the root path ('/') to the appropriate area depending on
 * authentication state and user role.
 */
export const homeRedirectGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);
  return router.parseUrl(authService.getDefaultRouteForUser());
};
