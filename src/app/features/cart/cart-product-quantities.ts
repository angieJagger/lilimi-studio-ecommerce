import type { SweatshirtCartItem, SweatshirtConfiguration } from './cart-item.model';

export interface CartProductQuantities {
  readonly productQuantity: number;
  readonly stockQuantity: number;
}

type GarmentStockConfiguration = Pick<SweatshirtConfiguration, 'fit' | 'size' | 'color'>;

export function hasSameGarmentStock(
  first: GarmentStockConfiguration,
  second: GarmentStockConfiguration,
): boolean {
  return first.fit === second.fit && first.size === second.size && first.color === second.color;
}

export function getGarmentCartQuantities(
  items: readonly SweatshirtCartItem[],
  productId: string,
  configuration: GarmentStockConfiguration,
): CartProductQuantities {
  let productQuantity = 0;
  let stockQuantity = 0;

  for (const item of items) {
    if (item.productId !== productId) {
      continue;
    }

    productQuantity += item.quantity;

    if (hasSameGarmentStock(item.configuration, configuration)) {
      stockQuantity += item.quantity;
    }
  }

  return { productQuantity, stockQuantity };
}
