export interface ProductLimitFeedback {
  readonly key: 'cart.productLimit' | 'cart.productLimitReached';
  readonly max: number | null;
}

export function getProductLimitFeedback(
  maxQuantity: number,
  otherStockQuantity = 0,
): ProductLimitFeedback {
  if (maxQuantity === 0) {
    return {
      key: 'cart.productLimitReached',
      max: null,
    };
  }

  return {
    key: 'cart.productLimit',
    max: maxQuantity + otherStockQuantity,
  };
}
