import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';

import { AuthService } from '../../../services/auth/auth-service';
import { createAuthServiceMock } from '../../../testing/test-doubles';
import { SideNavigation } from './side-navigation';

describe('SideNavigation', () => {
  let component: SideNavigation;
  let fixture: ComponentFixture<SideNavigation>;
  let authService: ReturnType<typeof createAuthServiceMock>;
  let router: Router;

  beforeEach(async () => {
    authService = createAuthServiceMock();
    await TestBed.configureTestingModule({
      imports: [SideNavigation],
      providers: [provideRouter([]), { provide: AuthService, useValue: authService }],
    })
      .compileComponents();

    fixture = TestBed.createComponent(SideNavigation);
    component = fixture.componentInstance;
    router = TestBed.inject(Router);
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
    expect(fixture.nativeElement.querySelectorAll('a')).toHaveLength(3);
  });

  it('navigates to the compose page', () => {
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    component.createMail();

    expect(navigate).toHaveBeenCalledWith(['/mails/create']);
  });

  it('delegates logout to the authentication service', () => {
    component.logout();

    expect(authService.logout).toHaveBeenCalledOnce();
  });
});
