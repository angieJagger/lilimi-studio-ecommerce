import { Injectable } from '@angular/core';
import { Translation, TranslocoLoader } from '@jsverse/transloco';
import { defer, Observable, throwError } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class TranslationLoader implements TranslocoLoader {
  getTranslation(lang: string): Observable<Translation> {
    switch (lang) {
      case 'pl':
        return defer(() => import('./pl').then((m) => m.pl));
      case 'en':
        return defer(() => import('./en').then((m) => m.en));
      default:
        return throwError(() => new Error(`Unsupported language: ${lang}`));
    }
  }
}
