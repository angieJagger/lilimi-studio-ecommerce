const MAX_INTEGER_VALUE = 2_147_483_647;

export type OrderQuantityLimitResult =
  { readonly valid: true; readonly value: number | null } | { readonly valid: false };

export function parseOrderQuantityLimit(input: string): OrderQuantityLimitResult {
  const normalized = input.trim();

  if (normalized === '') {
    return { valid: true, value: null };
  }

  if (!/^[0-9]+$/.test(normalized)) {
    return { valid: false };
  }

  const quantity = Number(normalized);

  if (!Number.isSafeInteger(quantity) || quantity < 1 || quantity > MAX_INTEGER_VALUE) {
    return { valid: false };
  }

  return { valid: true, value: quantity };
}
