import { Component, inject, OnInit } from '@angular/core';
import { ActivatedRoute, ResolveFn, RouterLink } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { injectErrorResponse } from '../error-response';

export type ErrorPageCode = 403 | 404 | 503;

interface ErrorPageContent {
  /** Translation scope with label, title, description, primary, secondary and documentTitle. */
  readonly translationKey: string;
  readonly image: { readonly src: string; readonly width: number; readonly height: number };
  /** Link segments after the language prefix (['services'] -> /pl/services) or 'reload'. */
  readonly primaryLink: readonly string[] | 'reload';
  readonly secondaryLink: readonly string[];
}

const ERROR_PAGES: Record<ErrorPageCode, ErrorPageContent> = {
  403: {
    translationKey: 'errors.forbidden',
    image: { src: '/images/errors/error-403.webp', width: 912, height: 774 },
    primaryLink: ['account', 'login'],
    secondaryLink: [],
  },
  404: {
    translationKey: 'errors.notFound',
    image: { src: '/images/errors/error-404.webp', width: 912, height: 522 },
    primaryLink: [],
    secondaryLink: ['services'],
  },
  503: {
    translationKey: 'errors.unavailable',
    image: { src: '/images/errors/error-503.webp', width: 912, height: 629 },
    primaryLink: 'reload',
    secondaryLink: ['contact'],
  },
};

/** Route `title` of an error page, translated into the active language. */
export function errorPageTitle(code: ErrorPageCode): ResolveFn<string> {
  return () =>
    inject(TranslocoService).translate(`${ERROR_PAGES[code].translationKey}.documentTitle`);
}

/**
 * Error page in the shop layout, chosen by the route data `errorCode`.
 * On the server it sets the HTTP status of the response; it is always noindex.
 * The document title comes from the route (see errorPageTitle and AppTitleStrategy).
 */
@Component({
  imports: [RouterLink, TranslocoPipe],
  selector: 'app-error-page',
  styleUrl: './error-page.scss',
  templateUrl: './error-page.html',
})
export class ErrorPage implements OnInit {
  private readonly errorResponse = injectErrorResponse();
  private readonly language = inject(TranslocoService).getActiveLang();

  protected readonly errorCode: ErrorPageCode =
    inject(ActivatedRoute).snapshot.data['errorCode'] ?? 404;
  protected readonly page = ERROR_PAGES[this.errorCode];
  protected readonly primaryLink =
    this.page.primaryLink === 'reload' ? null : ['/', this.language, ...this.page.primaryLink];
  protected readonly secondaryLink = ['/', this.language, ...this.page.secondaryLink];

  ngOnInit(): void {
    this.errorResponse.mark(this.errorCode);
  }

  protected reload(): void {
    location.reload();
  }
}
