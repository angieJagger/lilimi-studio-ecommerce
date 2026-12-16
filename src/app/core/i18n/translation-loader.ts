import { Injectable } from '@angular/core';
import { Translation, TranslocoLoader } from '@jsverse/transloco';
import { defer, Observable, throwError } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class TranslationLoader implements TranslocoLoader {
  getTranslation(lang: string): Observable<Translation> {
    switch (lang) {
      case 'pl':
        return defer(() => import('./pl.json').then(m => m.default));
      case 'en':
        return defer(() => import('./en.json').then(m => m.default));
      default:
        return throwError(() => new Error(`Unsupported language: ${lang}`));
    }
  }
}
