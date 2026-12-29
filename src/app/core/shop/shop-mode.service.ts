import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of } from 'rxjs';
import { API_BASE_URL } from '../api/api-base-url';

@Injectable({ providedIn: 'root' })
export class ShopModeService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(API_BASE_URL);

  // One request per application instance. Missing configuration keeps the notice visible.
  readonly demo = toSignal(
    this.http.get<unknown>(`${this.baseUrl}/shop/configuration`).pipe(
      map((value) => !(
        typeof value === 'object' && value !== null &&
        'demo' in value && value.demo === false
      )),
      catchError(() => of(true)),
    ),
    { initialValue: true },
  );
}
