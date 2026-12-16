import { Injectable, signal } from '@angular/core';

const storageKey = 'lilimi.checkout.lastGuestOrder';

@Injectable({ providedIn: 'root' })
export class GuestPaymentRecovery {
  private readonly lastOrder = signal(this.read());
  readonly orderId = this.lastOrder.asReadonly();

  remember(id: string | null): void {
    this.lastOrder.set(id);
    try {
      if (id) {
        sessionStorage.setItem(storageKey, id);
      } else {
        sessionStorage.removeItem(storageKey);
      }
    } catch {
      // Storage can be blocked. Keep checkout usable in memory.
    }
  }

  private read(): string | null {
    try {
      const id = sessionStorage.getItem(storageKey);
      return id && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(id) ? id : null;
    } catch {
      return null;
    }
  }
}
