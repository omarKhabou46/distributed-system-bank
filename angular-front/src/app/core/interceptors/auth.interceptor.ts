import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { environment, PROTECTED_API_BASE_URLS } from '../../../environments/environment';
import { AuthService } from '../auth/auth.service';

function isKeycloakRequest(url: string): boolean {
  return url.startsWith(environment.keycloak.url);
}

function isProtectedBackendRequest(url: string): boolean {
  if (isKeycloakRequest(url)) {
    return false;
  }
  return PROTECTED_API_BASE_URLS.some((baseUrl) => url.startsWith(baseUrl));
}

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  // Never modify requests targeting Keycloak or external third-party hosts
  if (!isProtectedBackendRequest(req.url)) {
    return next(req);
  }

  const authService = inject(AuthService);
  const router = inject(Router);

  return from(authService.getValidToken()).pipe(
    switchMap((token) => {
      const authorizedReq = token
        ? req.clone({
            setHeaders: {
              Authorization: `Bearer ${token}`,
            },
          })
        : req;

      return next(authorizedReq);
    }),
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse) {
        if (error.status === 401) {
          authService.clearSession();
          const currentUrl = router.url;
          if (!currentUrl.startsWith('/login')) {
            void router.navigate(['/login'], {
              queryParams: {
                reason: 'session_expired',
                ...(currentUrl && currentUrl !== '/' ? { returnUrl: currentUrl } : {}),
              },
            });
          }
        } else if (error.status === 403) {
          if (!router.url.startsWith('/unauthorized')) {
            void router.navigate(['/unauthorized']);
          }
        }
      }

      return throwError(() => error);
    })
  );
};
