import { getProductLimitFeedback } from './product-limit-feedback';

describe('getProductLimitFeedback', () => {
  it('should return the product limit when no other stock quantity is provided', () => {
    expect(getProductLimitFeedback(5)).toEqual({
      key: 'cart.productLimit',
      max: 5,
    });
  });

  it('should include quantities from other variants in the total product limit', () => {
    expect(getProductLimitFeedback(2, 3)).toEqual({
      key: 'cart.productLimit',
      max: 5,
    });
  });

  it('should report an exhausted limit without inferring the original maximum', () => {
    expect(getProductLimitFeedback(0, 3)).toEqual({
      key: 'cart.productLimitReached',
      max: null,
    });
  });

  it('should report an exhausted limit when both quantities are zero', () => {
    expect(getProductLimitFeedback(0)).toEqual({
      key: 'cart.productLimitReached',
      max: null,
    });
  });
});
