import type { Signal, WritableSignal } from '@angular/core';
import { email, form, required, validate } from '@angular/forms/signals';
import type { OrderAddress, OrderContact } from './order.model';

function rejectBlank(value: string, message: string) {
  return value.length > 0 && value.trim() === '' ? { kind: 'blank', message } : undefined;
}

export function createContactForm(model: WritableSignal<Required<OrderContact>>) {
  return form(model, (path) => {
    const nameRequired = 'checkout.errors.nameRequired';
    required(path.fullName, { message: nameRequired });
    validate(path.fullName, ({ value }) => rejectBlank(value(), nameRequired));
    required(path.email, { message: 'checkout.errors.emailRequired' });
    email(path.email, { message: 'checkout.errors.emailInvalid' });
  });
}

export function createAddressForm(
  model: WritableSignal<Required<Omit<OrderAddress, 'countryCode'>>>,
  requiresAddress: Signal<boolean>,
) {
  return form(model, (path) => {
    const message = 'checkout.errors.addressRequired';
    for (const field of ['addressLine1', 'postalCode', 'city'] as const) {
      required(path[field], { when: () => requiresAddress(), message });
      validate(path[field], ({ value }) =>
        requiresAddress() ? rejectBlank(value(), message) : undefined,
      );
    }

    validate(path.postalCode, ({ value }) => {
      const code = value().trim();
      if (!requiresAddress() || !code || /^\d{2}-\d{3}$/.test(code)) {
        return undefined;
      }
      return { kind: 'postalCode', message: 'checkout.errors.postalCodeInvalid' };
    });
  });
}
