import { afterEach, describe, expect, it, vi } from 'vitest';
import { GuestPaymentRecovery } from './guest-payment-recovery.service';

describe('GuestPaymentRecovery', () => {
  const id = '7c82dd0f-9289-4a9e-bf58-05b415d6da48';

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('should recover only the last ID in the same tab and allow clearing it', () => {
    const data = new Map<string, string>();
    vi.stubGlobal('sessionStorage', {
      getItem: (key: string) => data.get(key) ?? null,
      setItem: (key: string, value: string) => data.set(key, value),
      removeItem: (key: string) => data.delete(key),
    });

    new GuestPaymentRecovery().remember(id);
    expect([...data.values()]).toEqual([id]);
    const reloaded = new GuestPaymentRecovery();
    expect(reloaded.orderId()).toBe(id);
    reloaded.remember(null);
    expect(new GuestPaymentRecovery().orderId()).toBeNull();
  });

  it('should ignore a malformed identifier', () => {
    vi.stubGlobal('sessionStorage', { getItem: () => 'invalid' });
    expect(new GuestPaymentRecovery().orderId()).toBeNull();
  });

  it('should keep checkout usable if storage is blocked', () => {
    const blocked = () => {
      throw new Error('Storage disabled');
    };
    vi.stubGlobal('sessionStorage', { getItem: blocked, setItem: blocked, removeItem: blocked });

    const recovery = new GuestPaymentRecovery();
    expect(recovery.orderId()).toBeNull();
    recovery.remember(id);
    expect(recovery.orderId()).toBe(id);
    recovery.remember(null);
    expect(recovery.orderId()).toBeNull();
  });
});
