import { BasePage } from './BasePage';

/** Page Object for the `/login` authentication page. */
export class LoginPage extends BasePage {
  protected path = '/login';

  readonly email = this.page.locator('#login-email');
  readonly password = this.page.locator('#login-password');
  readonly submit = this.page.locator('form button[type="submit"]');

  /** Fills in credentials and submits the login form. */
  async login(email: string, password: string) {
    await this.email.fill(email);
    await this.password.fill(password);
    await this.submit.click();
  }
}
