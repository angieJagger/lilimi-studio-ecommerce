import type { PhysicalCartItem, SweatshirtCartItem } from '../cart/cart-item.model';
import type { DeliveryMethod } from './delivery.model';
import type {
  CreateOrderRequest,
  OrderAddress,
  OrderContact,
  OrderDelivery,
  OrderItem,
} from './order.model';

interface CheckoutDetails {
  language: CreateOrderRequest['language'];
  contact: Required<OrderContact>;
  address: Required<Omit<OrderAddress, 'countryCode'>>;
  requiresShipping: boolean;
  method: DeliveryMethod | undefined;
  patterns: readonly { id: string }[];
  physicalItems: readonly PhysicalCartItem[];
  sweatshirts: readonly SweatshirtCartItem[];
}

export function mapCheckoutRequest(input: CheckoutDetails): CreateOrderRequest | null {
  const { address, method, contact } = input;
  const phone = contact.phone.trim();
  let delivery: OrderDelivery = { kind: 'digital' };

  if (input.requiresShipping) {
    if (method?.kind !== 'courier' || method.id === 'inpost-locker') {
      return null;
    }

    const addressLine2 = address.addressLine2.trim();
    delivery = {
      kind: 'courier',
      methodId: method.id,
      address: {
        addressLine1: address.addressLine1.trim(),
        ...(addressLine2 ? { addressLine2 } : {}),
        postalCode: address.postalCode.trim(),
        city: address.city.trim(),
        countryCode: 'PL',
      },
    };
  }

  // Keep the item and field order stable for retries from older clients.
  const items: OrderItem[] = input.patterns.map(({ id }) => ({
    kind: 'digital',
    productId: id,
    quantity: 1,
  }));
  items.push(...input.physicalItems);

  for (const { productId, patternId, configuration, quantity } of input.sweatshirts) {
    const { fit, size, color, embroideryOptionId } = configuration;
    items.push({
      kind: 'sweatshirt',
      productId,
      patternId,
      configuration: { fit, size, color, embroideryOptionId },
      quantity,
    });
  }

  return {
    language: input.language,
    contact: {
      fullName: contact.fullName.trim(),
      email: contact.email.trim(),
      ...(phone ? { phone } : {}),
    },
    delivery,
    items,
  };
}
