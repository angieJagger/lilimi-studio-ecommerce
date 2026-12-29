import { inject, Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import type { Observable } from 'rxjs';
import { API_BASE_URL } from '../../core/api/api-base-url';
import type { CreateOrderRequest, CreateOrderResponse } from './order.model';

import { switchMap } from 'rxjs';
import { CsrfService } from '../../core/auth/csrf.service';

@Injectable({
  providedIn: 'root',
})
export class OrderApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(API_BASE_URL);
  private readonly csrf = inject(CsrfService);

  getGuestPayment(orderId: string): Observable<CreateOrderResponse> {
    return this.http.get<CreateOrderResponse>(
      `${this.baseUrl}/orders/${encodeURIComponent(orderId)}/guest-payment`,
      { transferCache: false },
    );
  }

  createOrder(
    request: CreateOrderRequest,
    idempotencyKey: string,
    turnstileToken?: string | null,
    expectedTotalInGrosz?: number,
  ): Observable<CreateOrderResponse> {
    const headers: Record<string, string> = {
      'Idempotency-Key': idempotencyKey,
    };

    if (expectedTotalInGrosz !== undefined) {
      headers['X-Expected-Total-In-Grosz'] = String(expectedTotalInGrosz);
    }

    if (turnstileToken) {
      headers['X-Turnstile-Token'] = turnstileToken;
    }

    return this.csrf
      .initialize(true)
      .pipe(
        switchMap(() =>
          this.http.post<CreateOrderResponse>(`${this.baseUrl}/orders`, request, { headers }),
        ),
      );
  }
}
