import { TestBed } from '@angular/core/testing';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { Observable, of } from 'rxjs';
import { vi } from 'vitest';

import { AuthService } from './auth-service';

describe('AuthService', () => {
  let service: AuthService;
  let oidcSecurityService: {
    authorize: ReturnType<typeof vi.fn>;
    logoff: ReturnType<typeof vi.fn>;
    getAccessToken: ReturnType<typeof vi.fn>;
    getUserData: ReturnType<typeof vi.fn>;
    isAuthenticated$: Observable<{ isAuthenticated: boolean }>;
  };

  beforeEach(() => {
    oidcSecurityService = {
      authorize: vi.fn(),
      logoff: vi.fn(() => of(null)),
      getAccessToken: vi.fn(() => 'test-access-token'),
      getUserData: vi.fn(() => of({ email: 'agent@example.test' })),
      isAuthenticated$: of({ isAuthenticated: true }),
    };
    TestBed.configureTestingModule({
      providers: [{ provide: OidcSecurityService, useValue: oidcSecurityService }],
    });
    service = TestBed.inject(AuthService);
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('delegates login to the OIDC client', () => {
    service.login();

    expect(oidcSecurityService.authorize).toHaveBeenCalledOnce();
  });

  it('delegates logout to the OIDC client', () => {
    service.logout();

    expect(oidcSecurityService.logoff).toHaveBeenCalledOnce();
  });
});
