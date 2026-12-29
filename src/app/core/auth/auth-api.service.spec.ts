import { HttpErrorResponse, HttpParams, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { API_BASE_URL } from '../api/api-base-url';
import { AuthApiService, type AuthSessionState } from './auth-api.service';
import type { CurrentUser } from './auth.model';

describe('AuthApiService', () => {
  let service: AuthApiService;
  let http: HttpTestingController;

  const currentUser: CurrentUser = {
    email: 'admin@example.com',
    roles: ['ADMIN'],
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: API_BASE_URL, useValue: '/api' },
      ],
    });

    service = TestBed.inject(AuthApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
  });

  function completeCsrfRequest(): void {
    const pending = http.expectOne('/api/auth/csrf');

    expect(pending.request.method).toBe('GET');

    pending.flush(null, {
      status: 204,
      statusText: 'No Content',
    });
  }

  it('should send the Turnstile token when registering', () => {
    service
      .register(
        {
          email: '  customer@example.com  ',
          password: 'Customer-password!',
          language: 'pl',
        },
        'test-turnstile-token',
      )
      .subscribe();

    http.expectNone('/api/auth/register');

    completeCsrfRequest();

    const pending = http.expectOne('/api/auth/register');

    expect(pending.request.method).toBe('POST');
    expect(pending.request.headers.get('X-Turnstile-Token')).toBe('test-turnstile-token');
    expect(pending.request.body).toEqual({
      email: 'customer@example.com',
      password: 'Customer-password!',
      language: 'pl',
    });

    pending.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    http.expectNone('/api/auth/me');
  });

  it('should read the current user', () => {
    let result: CurrentUser | undefined;

    service.getCurrentUser().subscribe((user) => {
      result = user;
    });

    const pending = http.expectOne('/api/auth/me');

    expect(pending.request.method).toBe('GET');

    pending.flush(currentUser);

    expect(result).toEqual(currentUser);
  });

  it('should initialize CSRF, log in, renew CSRF and read the current user', () => {
    let result: CurrentUser | null | undefined;

    service
      .login({
        email: '  admin@example.com  ',
        password: ' Test-only-password! ',
      })
      .subscribe((user) => {
        result = user;
      });

    http.expectNone('/api/auth/login');

    completeCsrfRequest();

    const login = http.expectOne('/api/auth/login');

    expect(login.request.method).toBe('POST');
    expect(login.request.body).toBeInstanceOf(HttpParams);

    const body = login.request.body as HttpParams;

    expect(body.get('email')).toBe('admin@example.com');
    expect(body.get('password')).toBe(' Test-only-password! ');

    http.expectNone('/api/auth/me');

    login.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    http.expectNone('/api/auth/me');

    completeCsrfRequest();

    const session = http.expectOne('/api/auth/me');

    expect(session.request.method).toBe('GET');

    session.flush(currentUser);

    expect(result).toEqual(currentUser);
  });

  it('should send the verification token when logging in', () => {
    service
      .login({ email: 'admin@example.com', password: 'Test-only-password!' }, 'login-token')
      .subscribe();

    completeCsrfRequest();

    const login = http.expectOne('/api/auth/login');

    expect(login.request.headers.get('X-Turnstile-Token')).toBe('login-token');

    login.flush(null, { status: 202, statusText: 'Accepted' });
    completeCsrfRequest();
  });

  it('should stop after rejected login and return the error', () => {
    let receivedError: HttpErrorResponse | undefined;

    service
      .login({
        email: 'admin@example.com',
        password: 'incorrect-password',
      })
      .subscribe({
        next: () => {
          throw new Error('Rejected login should not return a user');
        },
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

    completeCsrfRequest();

    const login = http.expectOne('/api/auth/login');

    login.flush(null, {
      status: 401,
      statusText: 'Unauthorized',
    });

    expect(receivedError?.status).toBe(401);

    http.expectNone('/api/auth/csrf');
    http.expectNone('/api/auth/me');
  });

  it('should initialize CSRF, log out and renew CSRF before completing', () => {
    let completed = false;

    service.logout().subscribe({
      complete: () => {
        completed = true;
      },
    });

    http.expectNone('/api/auth/logout');

    completeCsrfRequest();

    const logout = http.expectOne('/api/auth/logout');

    expect(logout.request.method).toBe('POST');
    expect(logout.request.body).toBeNull();

    logout.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    expect(completed).toBe(false);

    completeCsrfRequest();

    expect(completed).toBe(true);
  });

  it('should not send login data when CSRF initialization fails', () => {
    let receivedError: HttpErrorResponse | undefined;

    service
      .login({
        email: 'admin@example.com',
        password: 'Test-only-password!',
      })
      .subscribe({
        next: () => {
          throw new Error('Failed CSRF initialization should not return a user');
        },
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

    http.expectOne('/api/auth/csrf').flush(null, {
      status: 503,
      statusText: 'Service Unavailable',
    });

    expect(receivedError?.status).toBe(503);

    http.expectNone('/api/auth/login');
    http.expectNone('/api/auth/me');
  });
    it('should initialize CSRF and register without logging in', () => {
      let completed = false;

      service
        .register({
          email: '  customer@example.com  ',
          password: ' Customer-password! ',
        })
        .subscribe({
          complete: () => {
            completed = true;
          },
        });

      http.expectNone('/api/auth/register');

      completeCsrfRequest();

      const registration = http.expectOne('/api/auth/register');

      expect(registration.request.method).toBe('POST');
      expect(registration.request.body).toEqual({
        email: 'customer@example.com',
        password: ' Customer-password! ',
      });

      registration.flush(null, {
        status: 201,
        statusText: 'Created',
      });

      expect(completed).toBe(true);
      http.expectNone('/api/auth/login');
      http.expectNone('/api/auth/me');
    });

    it('should return a duplicate email error without logging in', () => {
      let receivedError: HttpErrorResponse | undefined;

      service
        .register({
          email: 'customer@example.com',
          password: 'Customer-password!',
        })
        .subscribe({
          next: () => {
            throw new Error('Rejected registration should not succeed');
          },
          error: (error: HttpErrorResponse) => {
            receivedError = error;
          },
        });

      completeCsrfRequest();

      http.expectOne('/api/auth/register').flush(null, {
        status: 409,
        statusText: 'Conflict',
      });

      expect(receivedError?.status).toBe(409);
      http.expectNone('/api/auth/login');
      http.expectNone('/api/auth/me');
    });

    it('should not send registration data when CSRF initialization fails', () => {
      let receivedError: HttpErrorResponse | undefined;

      service
        .register({
          email: 'customer@example.com',
          password: 'Customer-password!',
        })
        .subscribe({
          next: () => {
            throw new Error('Failed CSRF initialization should not succeed');
          },
          error: (error: HttpErrorResponse) => {
            receivedError = error;
          },
        });

      http.expectOne('/api/auth/csrf').flush(null, {
        status: 503,
        statusText: 'Service Unavailable',
      });

      expect(receivedError?.status).toBe(503);
      http.expectNone('/api/auth/register');
    });

    it('should initialize CSRF before verifying an email', () => {
      const token = 'a'.repeat(43);
      let completed = false;

      service.verifyEmail(token).subscribe(() => {
        completed = true;
      });

      http.expectNone('/api/auth/verify-email');

      const csrf = http.expectOne('/api/auth/csrf');
      expect(csrf.request.method).toBe('GET');

      csrf.flush(null, {
        status: 204,
        statusText: 'No Content',
      });

      const pending = http.expectOne('/api/auth/verify-email');

      expect(pending.request.method).toBe('POST');
      expect(pending.request.body).toEqual({ token });

      pending.flush(null, {
        status: 204,
        statusText: 'No Content',
      });

      expect(completed).toBe(true);
    });

    it('should not verify an email when CSRF initialization fails', () => {
      let receivedError: HttpErrorResponse | undefined;

      service.verifyEmail('a'.repeat(43)).subscribe({
        next: () => {
          throw new Error('Verification should not proceed without CSRF');
        },
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

      http.expectOne('/api/auth/csrf').flush(null, {
        status: 503,
        statusText: 'Service Unavailable',
      });

      expect(receivedError?.status).toBe(503);
      http.expectNone('/api/auth/verify-email');
    });

    it('should initialize CSRF before resending a verification email', () => {
      let completed = false;

      service.resendVerification(' customer@example.com ', 'pl').subscribe(() => {
        completed = true;
      });

      http.expectNone('/api/auth/resend-verification');

      http.expectOne('/api/auth/csrf').flush(null, {
        status: 204,
        statusText: 'No Content',
      });

      const pending = http.expectOne('/api/auth/resend-verification');

      expect(pending.request.method).toBe('POST');
      expect(pending.request.body).toEqual({
        email: 'customer@example.com',
        language: 'pl',
      });

      pending.flush(null, {
        status: 204,
        statusText: 'No Content',
      });

      expect(completed).toBe(true);
    });
    it('should initialize CSRF before requesting a password reset', () => {
      let completed = false;

      service.requestPasswordReset(' customer@example.com ', 'pl').subscribe(() => {
        completed = true;
      });

      http.expectNone('/api/auth/request-password-reset');

      http.expectOne('/api/auth/csrf').flush(null, {
        status: 204,
        statusText: 'No Content',
      });

      const pending = http.expectOne('/api/auth/request-password-reset');

      expect(pending.request.method).toBe('POST');
      expect(pending.request.body).toEqual({
        email: 'customer@example.com',
        language: 'pl',
      });

      pending.flush(null, {
        status: 204,
        statusText: 'No Content',
      });

      expect(completed).toBe(true);
    });

    it('should initialize CSRF before resetting a password without trimming it', () => {
      const token = 'a'.repeat(43);
      const password = ' Changed-password-2026! ';
      let completed = false;

      service.resetPassword(token, password).subscribe(() => {
        completed = true;
      });

      http.expectNone('/api/auth/reset-password');

      http.expectOne('/api/auth/csrf').flush(null, {
        status: 204,
        statusText: 'No Content',
      });

      const pending = http.expectOne('/api/auth/reset-password');

      expect(pending.request.method).toBe('POST');
      expect(pending.request.body).toEqual({ token, password });

      pending.flush(null, {
        status: 204,
        statusText: 'No Content',
      });

      expect(completed).toBe(true);
    });

    it('should not request a password reset when CSRF initialization fails', () => {
      let receivedError: HttpErrorResponse | undefined;

      service.requestPasswordReset('customer@example.com', 'pl').subscribe({
        next: () => {
          throw new Error('Request should not proceed without CSRF');
        },
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

      http.expectOne('/api/auth/csrf').flush(null, {
        status: 503,
        statusText: 'Service Unavailable',
      });

      expect(receivedError?.status).toBe(503);
      http.expectNone('/api/auth/request-password-reset');
    });

    it('should not reset a password when CSRF initialization fails', () => {
      let receivedError: HttpErrorResponse | undefined;

      service.resetPassword('a'.repeat(43), 'Changed-password-2026!').subscribe({
        next: () => {
          throw new Error('Reset should not proceed without CSRF');
        },
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

      http.expectOne('/api/auth/csrf').flush(null, {
        status: 503,
        statusText: 'Service Unavailable',
      });

      expect(receivedError?.status).toBe(503);
      http.expectNone('/api/auth/reset-password');
    });

    it('should return pending MFA without requesting the current user', () => {
      let result: CurrentUser | null | undefined;

      service
        .login({
          email: 'admin@example.com',
          password: 'test-password',
        })
        .subscribe((user) => {
          result = user;
        });

      completeCsrfRequest();

      http.expectOne('/api/auth/login').flush(null, {
        status: 202,
        statusText: 'Accepted',
      });

      completeCsrfRequest();

      expect(result).toBeNull();
      http.expectNone('/api/auth/me');
    });

    it('should recognize a session awaiting MFA', () => {
      let result: AuthSessionState | undefined;

      service.getSessionState().subscribe((state) => {
        result = state;
      });

      http.expectOne('/api/auth/session').flush(null, {
        status: 204,
        statusText: 'No Content',
        headers: { 'X-MFA-Required': 'true' },
      });

      expect(result).toEqual({
        user: null,
        mfaRequired: true,
      });
    });

    it('should distinguish an anonymous session from pending MFA', () => {
      let result: AuthSessionState | undefined;

      service.getSessionState().subscribe((state) => {
        result = state;
      });

      http.expectOne('/api/auth/session').flush(null, {
        status: 204,
        statusText: 'No Content',
      });

      expect(result).toEqual({
        user: null,
        mfaRequired: false,
      });
    });
});
