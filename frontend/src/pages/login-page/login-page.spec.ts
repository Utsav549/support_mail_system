import { ComponentFixture, TestBed } from '@angular/core/testing';

import { AuthService } from '../../services/auth/auth-service';
import { createAuthServiceMock } from '../../testing/test-doubles';
import { LoginPage } from './login-page';

describe('LoginPage', () => {
  let component: LoginPage;
  let fixture: ComponentFixture<LoginPage>;
  let authService: ReturnType<typeof createAuthServiceMock>;

  beforeEach(async () => {
    authService = createAuthServiceMock();
    await TestBed.configureTestingModule({
      imports: [LoginPage],
      providers: [{ provide: AuthService, useValue: authService }],
    })
      .compileComponents();

    fixture = TestBed.createComponent(LoginPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('starts login through the authentication service', () => {
    const loginButton = fixture.nativeElement.querySelector('button') as HTMLButtonElement;

    loginButton.click();

    expect(authService.login).toHaveBeenCalledOnce();
  });
});
