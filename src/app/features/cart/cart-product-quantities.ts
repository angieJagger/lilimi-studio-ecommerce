import type { SweatshirtCartItem, SweatshirtConfiguration } from './cart-item.model';

export interface CartProductQuantities {
  readonly productQuantity: number;
  readonly stockQuantity: number;
}

export function getGarmentCartQuantities(
  items: readonly SweatshirtCartItem[],
  productId: string,
  configuration: Pick<SweatshirtConfiguration, 'fit' | 'size' | 'color'>,
): CartProductQuantities {
  let productQuantity = 0;
  let stockQuantity = 0;

  for (const item of items) {
    if (item.productId !== productId) {
      continue;
    }

    productQuantity += item.quantity;

    if (
      item.configuration.fit === configuration.fit &&
      item.configuration.size === configuration.size &&
      item.configuration.color === configuration.color
    ) {
      stockQuantity += item.quantity;
    }
  }

  return { productQuantity, stockQuantity };
}
