import { DestroyRef, inject, RESPONSE_INIT } from '@angular/core';
import { Meta } from '@angular/platform-browser';

export interface ErrorResponse {
  /**
   * Sets the HTTP status of the server response, stops caching of the response
   * and hides the page from search engines.
   */
  mark(status: number): void;
  /** Restores the robots tag the page had before `mark`, e.g. after the content has loaded. */
  clear(): void;
}

const ROBOTS_SELECTOR = "name='robots'";
const ERROR_MARKER = 'data-error-response';

/**
 * Marks the current page as an error page. Call it in an injection context
 * (a field initializer or a constructor); the previous robots tag is restored
 * when the calling component is destroyed.
 */
export function injectErrorResponse(): ErrorResponse {
  const responseInit = inject(RESPONSE_INIT, { optional: true });
  const meta = inject(Meta);
  // undefined: not marked; null: there was no robots tag before marking.
  let previousRobots: string | null | undefined;

  const clear = () => {
    if (previousRobots === undefined) {
      return;
    }

    meta.removeTag(ROBOTS_SELECTOR);

    if (previousRobots !== null) {
      meta.addTag({ name: 'robots', content: previousRobots });
    }

    previousRobots = undefined;
  };

  inject(DestroyRef).onDestroy(clear);

  return {
    mark(status: number): void {
      if (responseInit) {
        const headers = new Headers(responseInit.headers);
        headers.set('Cache-Control', 'no-store');

        responseInit.status = status;
        responseInit.headers = headers;
      }

      if (previousRobots === undefined) {
        const current = meta.getTag(ROBOTS_SELECTOR);
        // A tag marked by an error page (e.g. rendered on the server before hydration)
        // is not a previous state worth restoring.
        previousRobots = current?.hasAttribute(ERROR_MARKER) ? null : (current?.content ?? null);
      }

      meta.updateTag({ name: 'robots', content: 'noindex', [ERROR_MARKER]: '' });
    },
    clear,
  };
}
