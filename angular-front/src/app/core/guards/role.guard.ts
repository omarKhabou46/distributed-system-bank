import { inject } from '@angular/core';
import { ActivatedRouteSnapshot, CanActivateChildFn, CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { UserRole } from '../auth/auth.models';

function extractRequiredRoles(route: ActivatedRouteSnapshot): UserRole[] {
  const directRoles = route.data['roles'] as UserRole[] | undefined;
  if (Array.isArray(directRoles) && directRoles.length > 0) {
    return directRoles;
  }
  const parentRoles = route.parent?.data['roles'] as UserRole[] | undefined;
  return Array.isArray(parentRoles) ? parentRoles : [];
}

export const roleGuard: CanActivateFn = (route, state) => {
  const authService = inject(AuthService);
  const router = inject(Router);

  if (!authService.isAuthenticated()) {
    return router.createUrlTree(['/login'], {
      queryParams: state.url && state.url !== '/' ? { returnUrl: state.url } : undefined,
    });
  }

  const requiredRoles = extractRequiredRoles(route);
  if (requiredRoles.length === 0 || authService.hasAnyRole(requiredRoles)) {
    return true;
  }

  return router.createUrlTree(['/unauthorized']);
};

export const roleChildGuard: CanActivateChildFn = (childRoute, state) =>
  roleGuard(childRoute, state);
