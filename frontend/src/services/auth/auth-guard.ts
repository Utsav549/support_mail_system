import { inject, Injectable } from '@angular/core';
import { AuthService } from './auth-service';
import { CanActivate } from '@angular/router';
import { map, tap } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class AuthGuard implements CanActivate {
  private authService = inject(AuthService);

  public canActivate() {
    return this.authService.isAuthenticated().pipe(
      tap(({ isAuthenticated }) => {
        if (!isAuthenticated) {
          this.authService.login();
        }
      }),
      map(({ isAuthenticated }) => isAuthenticated),
    );
  }
}
