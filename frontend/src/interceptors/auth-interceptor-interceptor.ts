import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { switchMap, take } from 'rxjs';
import { API_BASE_URL } from '../constants';
import { AuthService } from '../services/auth/auth-service';

export const authInterceptorInterceptor: HttpInterceptorFn = (request, next) => {
  if (!request.url.startsWith(API_BASE_URL)) {
    return next(request);
  }

  const authService = inject(AuthService);

  return authService.getAccessToken().pipe(
    take(1),
    switchMap((accessToken) => {
      if (!accessToken) {
        return next(request);
      }

      return next(
        request.clone({
          setHeaders: { Authorization: `Bearer ${accessToken}` },
        }),
      );
    }),
  );
};
