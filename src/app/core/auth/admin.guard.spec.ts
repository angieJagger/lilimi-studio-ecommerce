import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  provideRouter,
  RedirectCommand,
  Router,
  RouterStateSnapshot,
  UrlTree,
  type GuardResult,
} from '@angular/router';
import { firstValueFrom, isObservable, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { adminGuard } from './admin.guard';
import { AuthSessionService } from './auth-session.service';

describe('adminGuard', () => {
  let router: Router;

  const session = {
    refresh: vi.fn(),
    mfaRequired: vi.fn(),
  };

  beforeEach(() => {
    session.mfaRequired.mockReset();
    session.mfaRequired.mockReturnValue(false);
    session.refresh.mockReset();

    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: AuthSessionService, useValue: session }],
    });

    router = TestBed.inject(Router);
  });

  async function checkAccess(url: string): Promise<GuardResult> {
    const result = TestBed.runInInjectionContext(() =>
      adminGuard({} as ActivatedRouteSnapshot, { url } as RouterStateSnapshot),
    );

    return isObservable(result) ? firstValueFrom(result) : result;
  }

  function expectLoginRedirect(result: GuardResult, expectedUrl: string): void {
    expect(result).toBeInstanceOf(UrlTree);

    if (!(result instanceof UrlTree)) {
      throw new Error('Expected a redirect to login');
    }

    expect(router.serializeUrl(result)).toBe(expectedUrl);
  }

  it('should allow an administrator to access the panel', async () => {
    session.refresh.mockReturnValue(
      of({
        email: 'admin@example.com',
        roles: ['ADMIN'],
      }),
    );

    const result = await checkAccess('/pl/admin/orders');

    expect(result).toBe(true);
    expect(session.refresh).toHaveBeenCalledOnce();
  });

  it('should redirect an anonymous user to Polish login', async () => {
    session.refresh.mockReturnValue(of(null));

    const result = await checkAccess('/pl/admin/orders');

    expectLoginRedirect(result, '/pl/account/login');
  });

  it('should redirect an anonymous user to English login', async () => {
    session.refresh.mockReturnValue(of(null));

    const result = await checkAccess('/en/admin/orders');

    expectLoginRedirect(result, '/en/account/login');
  });

  it.each([
    ['/pl/admin/orders', '/pl/403'],
    ['/en/admin/products', '/en/403'],
  ])('should show the 403 page to a customer opening %s', async (url, expectedUrl) => {
    session.refresh.mockReturnValue(
      of({
        email: 'customer@example.com',
        roles: ['CUSTOMER'],
      }),
    );

    const result = await checkAccess(url);

    expect(result).toBeInstanceOf(RedirectCommand);

    if (!(result instanceof RedirectCommand)) {
      throw new Error('Expected the 403 page');
    }

    expect(router.serializeUrl(result.redirectTo)).toBe(expectedUrl);
    expect(result.navigationBehaviorOptions?.skipLocationChange).toBe(true);
  });

  it.each([
    [503, '/en/admin/orders', '/en/503'],
    [0, '/pl/admin/products', '/pl/503'],
  ])(
    'should show the 503 page, not the login, when the session check fails with %s',
    async (status, url, expectedUrl) => {
      session.refresh.mockReturnValue(throwError(() => new HttpErrorResponse({ status })));

      const result = await checkAccess(url);

      expect(result).toBeInstanceOf(RedirectCommand);

      if (!(result instanceof RedirectCommand)) {
        throw new Error('Expected the 503 page');
      }

      expect(router.serializeUrl(result.redirectTo)).toBe(expectedUrl);
      expect(result.navigationBehaviorOptions?.skipLocationChange).toBe(true);
    },
  );

  it('should redirect an administrator awaiting MFA to Polish verification', async () => {
    session.refresh.mockReturnValue(of(null));
    session.mfaRequired.mockReturnValue(true);

    const result = await checkAccess('/pl/admin/orders');

    expectLoginRedirect(result, '/pl/account/mfa');
  });

  it('should redirect an administrator awaiting MFA to English verification', async () => {
    session.refresh.mockReturnValue(of(null));
    session.mfaRequired.mockReturnValue(true);

    const result = await checkAccess('/en/admin/products');

    expectLoginRedirect(result, '/en/account/mfa');
  });
});
