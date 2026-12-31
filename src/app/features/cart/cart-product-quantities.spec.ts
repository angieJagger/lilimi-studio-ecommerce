import type { SweatshirtCartItem } from './cart-item.model';
import { getGarmentCartQuantities } from './cart-product-quantities';

describe('getGarmentCartQuantities', () => {
  const item: SweatshirtCartItem = {
    kind: 'sweatshirt',
    productId: 'embroidered-002',
    patternId: 'pattern-001',
    configuration: {
      fit: 'women',
      size: 'M',
      color: 'black',
      embroideryOptionId: 'small-front',
    },
    quantity: 5,
  };

  it('should return zero quantities for an empty cart', () => {
    expect(getGarmentCartQuantities([], item.productId, item.configuration)).toEqual({
      productQuantity: 0,
      stockQuantity: 0,
    });
  });

  it('should count matching product and stock quantities', () => {
    expect(getGarmentCartQuantities([item], item.productId, item.configuration)).toEqual({
      productQuantity: 5,
      stockQuantity: 5,
    });
  });

  it('should exclude other products', () => {
    const otherProduct = {
      ...item,
      productId: 'embroidered-004',
      quantity: 10,
    };

    expect(
      getGarmentCartQuantities([item, otherProduct], item.productId, item.configuration),
    ).toEqual({
      productQuantity: 5,
      stockQuantity: 5,
    });
  });

  it('should share stock across different embroidery patterns', () => {
    const otherPattern = {
      ...item,
      patternId: 'pattern-002',
      quantity: 3,
    };

    expect(
      getGarmentCartQuantities([item, otherPattern], item.productId, item.configuration),
    ).toEqual({
      productQuantity: 8,
      stockQuantity: 8,
    });
  });

  it('should share stock across different embroidery options', () => {
    const otherOption = {
      ...item,
      configuration: {
        ...item.configuration,
        embroideryOptionId: 'large-back',
      },
      quantity: 3,
    };

    expect(
      getGarmentCartQuantities([item, otherOption], item.productId, item.configuration),
    ).toEqual({
      productQuantity: 8,
      stockQuantity: 8,
    });
  });

  it.each([{ size: 'L' }, { color: 'white' }, { fit: 'men' }] as const)(
    'should count different stock variants only towards the product total: %j',
    (changes) => {
      const otherVariant = {
        ...item,
        configuration: {
          ...item.configuration,
          ...changes,
        },
        quantity: 12,
      };

      expect(
        getGarmentCartQuantities([item, otherVariant], item.productId, item.configuration),
      ).toEqual({
        productQuantity: 17,
        stockQuantity: 5,
      });
    },
  );
});
