import { inject, Injectable } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';

/** Title of pages whose route sets no `title` (the same as in index.html). */
export const DEFAULT_DOCUMENT_TITLE = 'Lilimi Studio';

/**
 * Sets the document title after every navigation: the route's `title` when it has one,
 * otherwise the default. Leaving a page with its own title (e.g. an error page) restores
 * the right title without the page having to remember it.
 */
@Injectable({ providedIn: 'root' })
export class AppTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title);

  override updateTitle(snapshot: RouterStateSnapshot): void {
    this.title.setTitle(this.buildTitle(snapshot) ?? DEFAULT_DOCUMENT_TITLE);
  }
}
