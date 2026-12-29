import { TranslocoService } from '@jsverse/transloco';
import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AuthApiService } from '../../core/auth/auth-api.service';
import type { CurrentUser } from '../../core/auth/auth.model';
import { getTranslocoTestingModule } from '../../testing/transloco-testing';
import { CustomerLogin } from './customer-login';
import { By } from '@angular/platform-browser';
import { TurnstileWidget } from '../../core/turnstile/turnstile-widget';
import { provideDisabledTurnstileTesting } from '../../testing/turnstile-testing';

describe('CustomerLogin', () => {
  let fixture: ComponentFixture<CustomerLogin>;
  let element: HTMLElement;
  let loginResult: Subject<CurrentUser | null>;
  let logoutResult: Subject<void>;

  const customer: CurrentUser = {
    email: 'customer@example.com',
    roles: ['CUSTOMER'],
  };

  const api = {
    getSessionState: vi.fn(),
    login: vi.fn(),
    logout: vi.fn(),
  };

  beforeEach(async () => {
    loginResult = new Subject<CurrentUser | null>();
    logoutResult = new Subject<void>();

    api.getSessionState.mockReset();
    api.getSessionState.mockReturnValue(of({ user: null, mfaRequired: false }));

    api.login.mockReset();
    api.login.mockReturnValue(loginResult.asObservable());

    api.logout.mockReset();
    api.logout.mockReturnValue(logoutResult.asObservable());

    await TestBed.configureTestingModule({
      imports: [CustomerLogin, getTranslocoTestingModule()],
      providers: [
        { provide: AuthApiService, useValue: api },
        provideRouter([]),
        provideDisabledTurnstileTesting(),
      ],
    }).compileComponents();

    await openPage();
  });

  async function openPage(): Promise<void> {
    fixture = TestBed.createComponent(CustomerLogin);
    element = fixture.nativeElement;
    await fixture.whenStable();
  }

  async function fillField(name: 'email' | 'password', value: string): Promise<void> {
    const input = element.querySelector<HTMLInputElement>(`#customer-login-${name}`)!;

    input.value = value;
    input.dispatchEvent(new Event('input', { bubbles: true }));
    await fixture.whenStable();
  }

  async function submitForm(): Promise<void> {
    element
      .querySelector<HTMLFormElement>('form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));

    await fixture.whenStable();
  }

  async function fillValidForm(): Promise<void> {
    await fillField('email', customer.email);
    await fillField('password', 'Customer-password!');
  }

  it('should distinguish rate limiting from invalid credentials and clear the password', async () => {
    TestBed.inject(TranslocoService).setActiveLang('en');
    await fixture.whenStable();
    await fillValidForm();
    await submitForm();
    loginResult.error(new HttpErrorResponse({ status: 429 }));
    await fixture.whenStable();
    expect(element.querySelector('[role="alert"]')?.textContent).toContain('Too many sign-in attempts');
    expect(element.querySelector<HTMLInputElement>('input[type="password"]')?.value).toBe('');
  });

  it('should reject an empty form without calling login', async () => {
    await submitForm();

    expect(api.login).not.toHaveBeenCalled();
    expect(element.querySelectorAll('[aria-invalid="true"]')).toHaveLength(2);
  });

  it('should submit once and show the authenticated customer', async () => {
    await fillValidForm();
    await submitForm();
    await submitForm();

  expect(api.login).toHaveBeenCalledExactlyOnceWith(
    {
      email: customer.email,
      password: 'Customer-password!',
    },
    null,
  );

    expect(element.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(true);

    loginResult.next(customer);
    loginResult.complete();
    await fixture.whenStable();

    expect(element.querySelector('form')).toBeNull();
    expect(element.querySelector('output')?.textContent).toContain(customer.email);
    expect(element.querySelector('a[href="/pl/admin/orders"]')).toBeNull();
  });

  it('should preserve email and clear the password after rejected login', async () => {
    await fillValidForm();
    await submitForm();

    loginResult.error(new HttpErrorResponse({ status: 401 }));
    await fixture.whenStable();

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'Niepoprawny adres e-mail lub hasło',
    );

    expect(element.querySelector<HTMLInputElement>('#customer-login-email')?.value).toBe(
      customer.email,
    );

    expect(element.querySelector<HTMLInputElement>('#customer-login-password')?.value).toBe('');

    expect(element.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(false);
  });

    function turnstileWidget(): TurnstileWidget {
      return fixture.debugElement.query(By.directive(TurnstileWidget))
        .componentInstance as TurnstileWidget;
    }

    function submitButton(): HTMLButtonElement {
      return element.querySelector<HTMLButtonElement>('button[type="submit"]')!;
    }

    async function failLogin(status: number, code?: string): Promise<void> {
      const failedLogin = loginResult;

      loginResult = new Subject<CurrentUser | null>();
      api.login.mockReturnValue(loginResult.asObservable());

      failedLogin.error(new HttpErrorResponse({ status, error: code ? { code } : null }));
      await fixture.whenStable();
    }

    async function requireVerification(): Promise<void> {
      await fillValidForm();
      await submitForm();
      await failLogin(403, 'LOGIN_VERIFICATION_REQUIRED');
    }

    it('should show verification only when the server requires it', async () => {
      expect(element.querySelector('app-turnstile-widget')).toBeNull();

      await requireVerification();

      expect(element.querySelector('app-turnstile-widget')).not.toBeNull();
      expect(element.querySelector('[role="alert"]')?.textContent).toContain(
        'potrzebna jest dodatkowa weryfikacja',
      );
      expect(element.querySelector<HTMLInputElement>('#customer-login-password')?.value).toBe(
        'Customer-password!',
      );
    });

      it('should clear verification when the email changes', async () => {
        await requireVerification();

        turnstileWidget().stateChange.emit({
          ready: true,
          token: 'previous-account-token',
        });

        await fixture.whenStable();
        await fillField('email', 'another@example.com');

        expect(element.querySelector('app-turnstile-widget')).toBeNull();
        expect(element.querySelector('[role="alert"]')).toBeNull();
        expect(element.querySelector<HTMLInputElement>('#customer-login-password')?.value).toBe('');

        await fillField('password', 'Another-password!');
        await submitForm();

        expect(api.login).toHaveBeenLastCalledWith(
          {
            email: 'another@example.com',
            password: 'Another-password!',
          },
          null,
        );
      });

      it('should preserve verification when only the email case changes', async () => {
        await requireVerification();

        await fillField('email', customer.email.toUpperCase());

        expect(element.querySelector('app-turnstile-widget')).not.toBeNull();
        expect(element.querySelector<HTMLInputElement>('#customer-login-password')?.value).toBe(
          'Customer-password!',
        );
      });

      it('should allow changing accounts when verification is unavailable', async () => {
        await requireVerification();

        turnstileWidget().stateChange.emit({
          ready: false,
          token: null,
        });

        await fixture.whenStable();

        expect(submitButton().disabled).toBe(true);

        await fillField('email', 'another@example.com');

        expect(element.querySelector('app-turnstile-widget')).toBeNull();
        expect(submitButton().disabled).toBe(false);
      });

    it('should wait for verification and then send its token', async () => {
      await requireVerification();

      turnstileWidget().stateChange.emit({ ready: false, token: null });
      await fixture.whenStable();

      expect(submitButton().disabled).toBe(true);
      await submitForm();
      expect(api.login).toHaveBeenCalledOnce();

      turnstileWidget().stateChange.emit({ ready: true, token: 'login-token' });
      await fixture.whenStable();

      expect(submitButton().disabled).toBe(false);
      await submitForm();

      expect(api.login).toHaveBeenLastCalledWith(
        { email: customer.email, password: 'Customer-password!' },
        'login-token',
      );
    });

    it.each([
      [401, undefined, 'Niepoprawny adres e-mail lub hasło'],
      [403, 'TURNSTILE_REJECTED', 'Weryfikacja wygasła'],
      [503, 'TURNSTILE_UNAVAILABLE', 'Nie udało się uruchomić weryfikacji'],
    ])('should renew the token after a failed attempt (%s %s)', async (status, code, message) => {
      await requireVerification();
      const reset = vi.spyOn(turnstileWidget(), 'reset');

      turnstileWidget().stateChange.emit({ ready: true, token: 'login-token' });
      await fixture.whenStable();
      await submitForm();
      await failLogin(status, code);

      expect(reset).toHaveBeenCalledOnce();
      expect(element.querySelector('[role="alert"]')?.textContent).toContain(message);
      expect(element.querySelector<HTMLInputElement>('#customer-login-password')?.value).toBe('');
    });

  it('should restore an existing customer session', async () => {
    fixture.destroy();
    api.getSessionState.mockReturnValue(of({ user: customer, mfaRequired: false }));

    await openPage();

    expect(element.querySelector('form')).toBeNull();
    expect(element.querySelector('output')?.textContent).toContain(customer.email);
  });

  it('should show the administrator panel link for an administrator', async () => {
    fixture.destroy();
    api.getSessionState.mockReturnValue(
      of({
        user: {
          email: 'admin@example.com',
          roles: ['ADMIN'],
        },
        mfaRequired: false,
      }),
    );

    await openPage();

    expect(element.querySelector('a[href="/pl/admin/orders"]')).not.toBeNull();
  });

  it('should show a session check failure', async () => {
    fixture.destroy();
    api.getSessionState.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 503 })));

    await openPage();

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'Nie udało się sprawdzić sesji',
    );
  });

  it('should clear the session after logout', async () => {
    fixture.destroy();
    api.getSessionState.mockReturnValue(of({ user: customer, mfaRequired: false }));

    await openPage();

    element.querySelector<HTMLButtonElement>('button')!.click();
    await fixture.whenStable();

    expect(api.logout).toHaveBeenCalledOnce();

    logoutResult.next();
    logoutResult.complete();
    await fixture.whenStable();

    expect(element.querySelector('form')).not.toBeNull();
    expect(element.querySelector<HTMLInputElement>('#customer-login-email')?.value).toBe('');
  });

  it('should preserve the session when logout fails', async () => {
    fixture.destroy();
    api.getSessionState.mockReturnValue(of({ user: customer, mfaRequired: false }));

    await openPage();

    element.querySelector<HTMLButtonElement>('button')!.click();
    await fixture.whenStable();

    logoutResult.error(new HttpErrorResponse({ status: 503 }));
    await fixture.whenStable();

    expect(element.querySelector('form')).toBeNull();
    expect(element.querySelector('output')?.textContent).toContain(customer.email);
    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'Nie udało się wylogować',
    );
  });

  it('should redirect to MFA after password-only administrator login', async () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    await fillValidForm();
    await submitForm();

    loginResult.next(null);
    loginResult.complete();
    await fixture.whenStable();

    expect(navigate).toHaveBeenCalledWith(['/', 'pl', 'account', 'mfa']);
    expect(element.querySelector<HTMLInputElement>('#customer-login-password')?.value).toBe('');
  });

  it('should resume pending MFA after refreshing the login page', async () => {
    fixture.destroy();

    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    api.getSessionState.mockReturnValue(
      of({
        user: null,
        mfaRequired: true,
      }),
    );

    await openPage();

    expect(navigate).toHaveBeenCalledWith(['/', 'pl', 'account', 'mfa']);
  });
});
