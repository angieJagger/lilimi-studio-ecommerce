import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';

import { HttpErrorResponse } from '@angular/common/http';
import { AdminMfaApiService } from '../../core/auth/admin-mfa-api.service';
import { AuthSessionService } from '../../core/auth/auth-session.service';
import { getTranslocoTestingModule } from '../../testing/transloco-testing';
import { AdminMfa } from './admin-mfa';

describe('AdminMfa', () => {
  let fixture: ComponentFixture<AdminMfa>;
  let element: HTMLElement;

  const api = {
    getStatus: vi.fn(),
    beginSetup: vi.fn(),
    activate: vi.fn(),
    verify: vi.fn(),
    recover: vi.fn(),
  };

  const session = {
    refresh: vi.fn(),
    logout: vi.fn(),
  };

  beforeEach(async () => {
    vi.resetAllMocks();

    api.getStatus.mockReturnValue(of({ enabled: true, verified: false }));

    await TestBed.configureTestingModule({
      imports: [AdminMfa, getTranslocoTestingModule()],
      providers: [
        provideRouter([]),
        { provide: AdminMfaApiService, useValue: api },
        { provide: AuthSessionService, useValue: session },
      ],
    }).compileComponents();

    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    fixture = TestBed.createComponent(AdminMfa);
    element = fixture.nativeElement;

    await fixture.whenStable();
  });

  async function submitCode(code: string): Promise<void> {
    const input = element.querySelector<HTMLInputElement>('#admin-mfa-code')!;

    input.value = code;
    input.dispatchEvent(new Event('input', { bubbles: true }));

    await fixture.whenStable();

    element.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();

    await fixture.whenStable();
  }

  async function renderWithMfaDisabled(): Promise<void> {
    fixture.destroy();

    api.getStatus.mockReturnValue(of({ enabled: false, verified: false }));

    fixture = TestBed.createComponent(AdminMfa);
    element = fixture.nativeElement;

    await fixture.whenStable();
  }

  async function activateMfa(): Promise<void> {
    await renderWithMfaDisabled();

    api.beginSetup.mockReturnValue(of({ secret: 'TESTSECRET123456' }));

    api.activate.mockReturnValue(
      of({
        recoveryCodes: ['ABCD-1234', 'EFGH-5678', 'IJKL-9012'],
      }),
    );

    element.querySelector<HTMLButtonElement>('button.button--primary')!.click();

    await fixture.whenStable();

    await submitCode('123456');
  }

  it('should display the verification form when MFA is enabled', () => {
    expect(api.getStatus).toHaveBeenCalledOnce();

    const input = element.querySelector<HTMLInputElement>('#admin-mfa-code');

    expect(input).not.toBeNull();
    expect(input?.getAttribute('inputmode')).toBe('numeric');
    expect(input?.getAttribute('autocomplete')).toBe('one-time-code');
    expect(input?.maxLength).toBe(6);

    expect(session.refresh).not.toHaveBeenCalled();
  });

  it('should verify a valid MFA code and navigate to the admin panel', async () => {
    api.verify.mockReturnValue(of(undefined));

    session.refresh.mockReturnValue(
      of({
        email: 'admin@example.com',
        roles: ['ADMIN'],
      }),
    );

    await submitCode('123456');

    expect(api.verify).toHaveBeenCalledExactlyOnceWith('123456');
    expect(api.recover).not.toHaveBeenCalled();
    expect(session.refresh).toHaveBeenCalledOnce();

    expect(TestBed.inject(Router).navigate).toHaveBeenCalledExactlyOnceWith(['/', 'pl', 'admin']);
  });

  it('should clear an invalid MFA code and display an error', async () => {
    api.verify.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 400 })));

    await submitCode('123456');

    const input = element.querySelector<HTMLInputElement>('#admin-mfa-code')!;
    const alert = element.querySelector('[role="alert"]');

    expect(api.verify).toHaveBeenCalledExactlyOnceWith('123456');
    expect(input.value).toBe('');
    expect(alert?.textContent).toContain('Kod jest niepoprawny, wygasł lub został już użyty.');

    expect(session.refresh).not.toHaveBeenCalled();
    expect(TestBed.inject(Router).navigate).not.toHaveBeenCalled();
  });

  it('should display a rate limit error after too many MFA attempts', async () => {
    api.verify.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 429 })));

    await submitCode('123456');

    const alert = element.querySelector('[role="alert"]');

    expect(alert?.textContent).toContain('Zbyt wiele prób. Spróbuj ponownie za 5 minut.');

    expect(session.refresh).not.toHaveBeenCalled();
    expect(TestBed.inject(Router).navigate).not.toHaveBeenCalled();
  });

  it('should redirect to login when the MFA session expires', async () => {
    api.verify.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 401 })));

    await submitCode('123456');

    expect(api.verify).toHaveBeenCalledExactlyOnceWith('123456');
    expect(session.refresh).not.toHaveBeenCalled();

    expect(TestBed.inject(Router).navigate).toHaveBeenCalledExactlyOnceWith([
      '/',
      'pl',
      'account',
      'login',
    ]);
  });

  it('should authenticate using a recovery code', async () => {
    api.recover.mockReturnValue(of(undefined));

    session.refresh.mockReturnValue(
      of({
        email: 'admin@example.com',
        roles: ['ADMIN'],
      }),
    );

    element.querySelector<HTMLButtonElement>('form + button')!.click();

    await fixture.whenStable();

    const input = element.querySelector<HTMLInputElement>('#admin-mfa-code')!;

    expect(input.getAttribute('inputmode')).toBe('text');
    expect(input.getAttribute('autocomplete')).toBe('off');
    expect(input.maxLength).toBe(64);

    await submitCode('ABCD-EFGH-1234');

    expect(api.recover).toHaveBeenCalledExactlyOnceWith('ABCD-EFGH-1234');
    expect(api.verify).not.toHaveBeenCalled();
    expect(session.refresh).toHaveBeenCalledOnce();

    expect(TestBed.inject(Router).navigate).toHaveBeenCalledExactlyOnceWith(['/', 'pl', 'admin']);
  });

  it('should clear the entered code when switching authentication modes', async () => {
    const input = element.querySelector<HTMLInputElement>('#admin-mfa-code')!;
    const toggle = element.querySelector<HTMLButtonElement>('form + button')!;

    input.value = '123456';
    input.dispatchEvent(new Event('input', { bubbles: true }));

    await fixture.whenStable();

    toggle.click();
    await fixture.whenStable();

    expect(input.value).toBe('');
    expect(input.maxLength).toBe(64);

    input.value = 'ABCD-EFGH-1234';
    input.dispatchEvent(new Event('input', { bubbles: true }));

    await fixture.whenStable();

    toggle.click();
    await fixture.whenStable();

    expect(input.value).toBe('');
    expect(input.maxLength).toBe(6);

    expect(api.verify).not.toHaveBeenCalled();
    expect(api.recover).not.toHaveBeenCalled();
  });

  it('should prevent duplicate submissions while verification is pending', async () => {
    const verification = new Subject<void>();

    api.verify.mockReturnValue(verification.asObservable());

    await submitCode('123456');

    const form = element.querySelector<HTMLFormElement>('form')!;
    const button = element.querySelector<HTMLButtonElement>('button[type="submit"]')!;
    const input = element.querySelector<HTMLInputElement>('#admin-mfa-code')!;

    expect(button.disabled).toBe(true);
    expect(input.readOnly).toBe(true);
    expect(form.getAttribute('aria-busy')).toBe('true');

    form.requestSubmit();
    await fixture.whenStable();

    expect(api.verify).toHaveBeenCalledTimes(1);

    verification.complete();
    await fixture.whenStable();

    expect(button.disabled).toBe(false);
    expect(input.readOnly).toBe(false);
    expect(form.getAttribute('aria-busy')).toBe('false');
  });

  it('should deny access when the refreshed user has no admin role', async () => {
    api.verify.mockReturnValue(of(undefined));

    session.refresh.mockReturnValue(
      of({
        email: 'customer@example.com',
        roles: ['CUSTOMER'],
      }),
    );

    await submitCode('123456');

    expect(api.verify).toHaveBeenCalledExactlyOnceWith('123456');
    expect(session.refresh).toHaveBeenCalledOnce();
    expect(TestBed.inject(Router).navigate).not.toHaveBeenCalled();

    const alert = element.querySelector('[role="alert"]');

    expect(alert).not.toBeNull();
  });

  it('should display setup instructions when MFA is disabled', async () => {
    await renderWithMfaDisabled();

    const setupButton = element.querySelector<HTMLButtonElement>('button.button--primary');

    expect(setupButton).not.toBeNull();
    expect(setupButton?.disabled).toBe(false);

    expect(element.querySelector('#admin-mfa-code')).toBeNull();
    expect(element.querySelector('#admin-mfa-secret')).toBeNull();

    expect(api.beginSetup).not.toHaveBeenCalled();
    expect(session.refresh).not.toHaveBeenCalled();
  });

  it('should display the MFA secret after starting setup', async () => {
    await renderWithMfaDisabled();

    api.beginSetup.mockReturnValue(of({ secret: 'TESTSECRET123456' }));

    element.querySelector<HTMLButtonElement>('button.button--primary')!.click();

    await fixture.whenStable();

    const secret = element.querySelector<HTMLInputElement>('#admin-mfa-secret');

    expect(api.beginSetup).toHaveBeenCalledOnce();
    expect(secret?.value).toBe('TESTSECRET123456');
    expect(secret?.readOnly).toBe(true);
    expect(secret?.getAttribute('autocomplete')).toBe('off');

    expect(element.querySelector('#admin-mfa-code')).not.toBeNull();

    expect(api.activate).not.toHaveBeenCalled();
    expect(session.refresh).not.toHaveBeenCalled();
  });

  it('should display recovery codes after successful MFA activation', async () => {
    await activateMfa();

    expect(api.activate).toHaveBeenCalledExactlyOnceWith('123456');

    const codes = Array.from(element.querySelectorAll('li code'), (code) =>
      code.textContent?.trim(),
    );

    expect(codes).toEqual(['ABCD-1234', 'EFGH-5678', 'IJKL-9012']);

    expect(element.querySelector('#admin-mfa-secret')).toBeNull();
    expect(element.querySelector('#admin-mfa-code')).toBeNull();

    expect(session.refresh).not.toHaveBeenCalled();
    expect(TestBed.inject(Router).navigate).not.toHaveBeenCalled();
  });

  it('should enter the admin panel after confirming recovery codes were saved', async () => {
    await activateMfa();

    session.refresh.mockReturnValue(
      of({
        email: 'admin@example.com',
        roles: ['ADMIN'],
      }),
    );

    element.querySelector<HTMLButtonElement>('button.button--primary')!.click();

    await fixture.whenStable();

    expect(element.querySelectorAll('li code')).toHaveLength(0);
    expect(element.querySelector('#admin-mfa-secret')).toBeNull();

    expect(session.refresh).toHaveBeenCalledOnce();

    expect(TestBed.inject(Router).navigate).toHaveBeenCalledExactlyOnceWith(['/', 'pl', 'admin']);
  });

  it('should enter the admin panel when MFA is already verified', async () => {
    fixture.destroy();

    api.getStatus.mockReturnValue(of({ enabled: true, verified: true }));

    session.refresh.mockReturnValue(
      of({
        email: 'admin@example.com',
        roles: ['ADMIN'],
      }),
    );

    fixture = TestBed.createComponent(AdminMfa);
    element = fixture.nativeElement;

    await fixture.whenStable();

    expect(session.refresh).toHaveBeenCalledOnce();
    expect(api.verify).not.toHaveBeenCalled();
    expect(api.recover).not.toHaveBeenCalled();
    expect(api.beginSetup).not.toHaveBeenCalled();

    expect(TestBed.inject(Router).navigate).toHaveBeenCalledExactlyOnceWith(['/', 'pl', 'admin']);
  });

  it('should logout and redirect to login during MFA verification', async () => {
    session.logout.mockReturnValue(of(undefined));

    const logoutButton = element.querySelector<HTMLButtonElement>(
      '.customer-login > button:last-child',
    )!;

    logoutButton.click();

    await fixture.whenStable();

    expect(session.logout).toHaveBeenCalledOnce();
    expect(session.refresh).not.toHaveBeenCalled();
    expect(api.verify).not.toHaveBeenCalled();

    expect(TestBed.inject(Router).navigate).toHaveBeenCalledExactlyOnceWith([
      '/',
      'pl',
      'account',
      'login',
    ]);
  });

  it('should display an error and allow retry when the server is unavailable', async () => {
    api.verify.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 503 })));

    await submitCode('123456');

    const alert = element.querySelector('[role="alert"]');
    const button = element.querySelector<HTMLButtonElement>('button[type="submit"]')!;

    expect(alert?.textContent).toContain('Nie udało się zakończyć weryfikacji. Spróbuj ponownie.');

    expect(button.disabled).toBe(false);
    expect(session.refresh).not.toHaveBeenCalled();
    expect(TestBed.inject(Router).navigate).not.toHaveBeenCalled();
  });
});
