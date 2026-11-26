import { Component, inject } from '@angular/core';
import { ButtonModule } from 'primeng/button';
import { AuthService } from '../../services/auth/auth-service';

@Component({
  selector: 'app-login-page',
  imports: [ButtonModule],
  templateUrl: './login-page.html',
})
export class LoginPage {
  private readonly authService = inject(AuthService);

  protected login() {
    this.authService.login();
  }
}
