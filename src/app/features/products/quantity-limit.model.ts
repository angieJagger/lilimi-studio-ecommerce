export type QuantityLimitReason = 'PRODUCT_LIMIT' | 'INSUFFICIENT_STOCK';

export interface QuantityLimit {
  readonly maxQuantity: number;
  readonly reason: QuantityLimitReason;
}
