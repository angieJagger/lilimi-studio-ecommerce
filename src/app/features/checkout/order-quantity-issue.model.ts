export type OrderQuantityIssue =
  OrderStockIssue | OrderProductQuantityIssue | OrderTotalQuantityIssue;

export interface OrderStockIssue {
  readonly kind: 'stock';
  readonly productId: string;
  readonly variantId: string | null;
  readonly maxQuantity: number;
}

export interface OrderProductQuantityIssue {
  readonly kind: 'product';
  readonly productId: string;
  readonly maxQuantity: number;
  readonly requestedQuantity: number;
}

export interface OrderTotalQuantityIssue {
  readonly kind: 'total';
  readonly maxQuantity: number;
  readonly requestedQuantity: number;
}
