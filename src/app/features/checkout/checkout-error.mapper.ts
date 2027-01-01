import type { OrderQuantityIssue } from './order-quantity-issue.model';
import { HttpErrorResponse } from '@angular/common/http';

export function getOrderErrorKey(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) {
    return 'checkout.orderErrors.generic';
  }

  if (error.status === 0) {
    return 'checkout.orderErrors.connection';
  }

  if (error.status === 429) {
    return 'checkout.orderErrors.tooManyRequests';
  }

  switch (error.error?.code) {
    case 'ORDER_PRODUCT_UNAVAILABLE':
      return 'checkout.orderErrors.unavailable';

    case 'ORDER_PRICE_CHANGED':
      return 'checkout.orderErrors.priceChanged';

    case 'ORDER_SUBMISSION_CONFLICT':
      return 'checkout.orderErrors.submissionConflict';

    case 'ORDER_DELIVERY_INVALID':
      return 'checkout.orderErrors.delivery';

    case 'ORDER_VALIDATION_FAILED':
    case 'ORDER_REQUEST_INVALID':
      return 'checkout.orderErrors.validation';

    case 'TURNSTILE_REJECTED':
      return 'turnstile.rejected';

    case 'TURNSTILE_UNAVAILABLE':
      return 'turnstile.unavailable';

    default:
      return 'checkout.orderErrors.generic';
  }
}

function isValidQuantity(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0;
}

function isValidIdentifier(value: unknown): value is string {
  return typeof value === 'string' && value.trim().length > 0;
}

export function getOrderQuantityIssue(error: unknown): OrderQuantityIssue | null {
  if (!(error instanceof HttpErrorResponse)) {
    return null;
  }

  const body: unknown = error.error;

  if (typeof body !== 'object' || body === null || Array.isArray(body)) {
    return null;
  }

  const { code, productId, variantId, maxQuantity, requestedQuantity } = body as Record<
    string,
    unknown
  >;

  if (!isValidQuantity(maxQuantity)) {
    return null;
  }

  if (error.status === 409 && code === 'ORDER_STOCK_LIMIT') {
    if (!isValidIdentifier(productId)) {
      return null;
    }

    if (variantId != null && !isValidIdentifier(variantId)) {
      return null;
    }

    return {
      kind: 'stock',
      productId,
      variantId: variantId ?? null,
      maxQuantity,
    };
  }

  if (
    error.status !== 422 ||
    maxQuantity === 0 ||
    !isValidQuantity(requestedQuantity) ||
    requestedQuantity <= maxQuantity
  ) {
    return null;
  }

  switch (code) {
    case 'ORDER_PRODUCT_QUANTITY_LIMIT':
      if (!isValidIdentifier(productId)) {
        return null;
      }

      return {
        kind: 'product',
        productId,
        maxQuantity,
        requestedQuantity,
      };

    case 'ORDER_TOTAL_QUANTITY_LIMIT':
      return {
        kind: 'total',
        maxQuantity,
        requestedQuantity,
      };

    default:
      return null;
  }
}
