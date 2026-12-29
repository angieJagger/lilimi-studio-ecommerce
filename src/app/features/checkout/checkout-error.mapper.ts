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

export function getOrderStockLimit(error: unknown) {
  if (
    !(error instanceof HttpErrorResponse) ||
    error.status !== 409 ||
    error.error?.code !== 'ORDER_STOCK_LIMIT'
  ) {
    return null;
  }

  const { maxQuantity, productId, variantId } = error.error;
  if (
    typeof maxQuantity !== 'number' ||
    !Number.isInteger(maxQuantity) ||
    maxQuantity < 0 ||
    typeof productId !== 'string'
  ) {
    return null;
  }

  return { max: maxQuantity, productId, variantId: typeof variantId === 'string' ? variantId : null };
}
