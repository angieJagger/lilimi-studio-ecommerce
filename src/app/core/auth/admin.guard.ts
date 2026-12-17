import { inject } from '@angular/core';
import { CanActivateFn, RedirectCommand, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { AuthSessionService } from './auth-session.service';

export const adminGuard: CanActivateFn = (_route, state) => {
  const session = inject(AuthSessionService);
  const router = inject(Router);

  const language = state.url.split('/')[1] === 'en' ? 'en' : 'pl';
  const loginUrl = router.createUrlTree(['/', language, 'account', 'login']);
  const mfaUrl = router.createUrlTree(['/', language, 'account', 'mfa']);
  // Error pages are shown at the same address, so a refresh retries the panel.
  const errorPage = (code: '403' | '503') =>
    new RedirectCommand(router.createUrlTree(['/', language, code]), {
      skipLocationChange: true,
    });

  return session.refresh().pipe(
    map((user) => {
      if (session.mfaRequired()) {
        return mfaUrl;
      }

      if (!user) {
        return loginUrl;
      }

      return user.roles.includes('ADMIN') ? true : errorPage('403');
    }),
    // An expired session (401) ends as user === null above. Any other failure means the
    // server could not check the session, so it is shown as unavailable, not as a logout.
    catchError(() => of(errorPage('503'))),
  );
};
