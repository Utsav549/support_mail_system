import { inject, Injectable } from '@angular/core';
import { OidcSecurityService } from 'angular-auth-oidc-client';

@Injectable({
  providedIn: 'root',
})
export class AuthService {
  private readonly oidcSecurityService = inject(OidcSecurityService);

  public login() {
    this.oidcSecurityService.authorize();
  }

  public logout() {
    this.oidcSecurityService.logoff().subscribe();
  }

  public isAuthenticated() {
    return this.oidcSecurityService.isAuthenticated$;
  }

  public getAccessToken() {
    return this.oidcSecurityService.getAccessToken();
  }

  public getUserData() {
    return this.oidcSecurityService.getUserData();
  }
}
