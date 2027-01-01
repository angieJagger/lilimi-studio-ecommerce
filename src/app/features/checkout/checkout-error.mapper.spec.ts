import { HttpErrorResponse } from '@angular/common/http';
import { getOrderQuantityIssue } from './checkout-error.mapper';

describe('getOrderQuantityIssue', () => {
  it('should map a stock limit for a physical product', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: {
        code: 'ORDER_STOCK_LIMIT',
        productId: 'physical-001',
        maxQuantity: 3,
      },
    });

    expect(getOrderQuantityIssue(error)).toEqual({
      kind: 'stock',
      productId: 'physical-001',
      variantId: null,
      maxQuantity: 3,
    });
  });

  it('should map a stock limit for a specific garment variant', () => {
    const variantId = 'c6ea36fc-7813-42f3-97d9-99306a88b242';

    const error = new HttpErrorResponse({
      status: 409,
      error: {
        code: 'ORDER_STOCK_LIMIT',
        productId: 'embroidered-002',
        variantId,
        maxQuantity: 5,
      },
    });

    expect(getOrderQuantityIssue(error)).toEqual({
      kind: 'stock',
      productId: 'embroidered-002',
      variantId,
      maxQuantity: 5,
    });
  });

  it('should preserve zero available stock', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: {
        code: 'ORDER_STOCK_LIMIT',
        productId: 'physical-001',
        maxQuantity: 0,
      },
    });

    expect(getOrderQuantityIssue(error)).toEqual({
      kind: 'stock',
      productId: 'physical-001',
      variantId: null,
      maxQuantity: 0,
    });
  });

  it('should map a product quantity limit across variants', () => {
    const error = new HttpErrorResponse({
      status: 422,
      error: {
        code: 'ORDER_PRODUCT_QUANTITY_LIMIT',
        productId: 'embroidered-002',
        maxQuantity: 80,
        requestedQuantity: 81,
      },
    });

    expect(getOrderQuantityIssue(error)).toEqual({
      kind: 'product',
      productId: 'embroidered-002',
      maxQuantity: 80,
      requestedQuantity: 81,
    });
  });

  it('should map a total order quantity limit', () => {
    const error = new HttpErrorResponse({
      status: 422,
      error: {
        code: 'ORDER_TOTAL_QUANTITY_LIMIT',
        maxQuantity: 500,
        requestedQuantity: 501,
      },
    });

    expect(getOrderQuantityIssue(error)).toEqual({
      kind: 'total',
      maxQuantity: 500,
      requestedQuantity: 501,
    });
  });

  it('should accept the smallest positive product quantity limit', () => {
    const error = new HttpErrorResponse({
      status: 422,
      error: {
        code: 'ORDER_PRODUCT_QUANTITY_LIMIT',
        productId: 'physical-001',
        maxQuantity: 1,
        requestedQuantity: 2,
      },
    });

    expect(getOrderQuantityIssue(error)).toEqual({
      kind: 'product',
      productId: 'physical-001',
      maxQuantity: 1,
      requestedQuantity: 2,
    });
  });

  it('should accept the largest safe requested quantity', () => {
    const error = new HttpErrorResponse({
      status: 422,
      error: {
        code: 'ORDER_TOTAL_QUANTITY_LIMIT',
        maxQuantity: 500,
        requestedQuantity: Number.MAX_SAFE_INTEGER,
      },
    });

    expect(getOrderQuantityIssue(error)).toEqual({
      kind: 'total',
      maxQuantity: 500,
      requestedQuantity: Number.MAX_SAFE_INTEGER,
    });
  });

  describe('business rule consistency', () => {
    const inconsistentQuantities = [
      {
        label: 'requested quantity below the limit',
        maxQuantity: 5,
        requestedQuantity: 4,
      },
      {
        label: 'requested quantity equal to the limit',
        maxQuantity: 5,
        requestedQuantity: 5,
      },
      {
        label: 'zero configured limit',
        maxQuantity: 0,
        requestedQuantity: 1,
      },
    ];

    it.each(inconsistentQuantities)(
      'should reject a product quantity issue with $label',
      ({ maxQuantity, requestedQuantity }) => {
        const error = new HttpErrorResponse({
          status: 422,
          error: {
            code: 'ORDER_PRODUCT_QUANTITY_LIMIT',
            productId: 'physical-001',
            maxQuantity,
            requestedQuantity,
          },
        });

        expect(getOrderQuantityIssue(error)).toBeNull();
      },
    );

    it.each(inconsistentQuantities)(
      'should reject a total quantity issue with $label',
      ({ maxQuantity, requestedQuantity }) => {
        const error = new HttpErrorResponse({
          status: 422,
          error: {
            code: 'ORDER_TOTAL_QUANTITY_LIMIT',
            maxQuantity,
            requestedQuantity,
          },
        });

        expect(getOrderQuantityIssue(error)).toBeNull();
      },
    );
  });

  describe('identifier validation', () => {
    const invalidIdentifiers = [
      { label: 'empty string', value: '' },
      { label: 'whitespace only', value: '   ' },
      { label: 'number', value: 123 },
      { label: 'boolean', value: false },
      { label: 'object', value: {} },
    ];

    const invalidProductIds = [
      ...invalidIdentifiers,
      { label: 'null', value: null },
      { label: 'undefined', value: undefined },
    ];

    it.each(invalidProductIds)(
      'should reject a stock limit with a $label productId',
      ({ value }) => {
        const error = new HttpErrorResponse({
          status: 409,
          error: {
            code: 'ORDER_STOCK_LIMIT',
            productId: value,
            maxQuantity: 3,
          },
        });

        expect(getOrderQuantityIssue(error)).toBeNull();
      },
    );

    it.each(invalidProductIds)(
      'should reject a product quantity limit with a $label productId',
      ({ value }) => {
        const error = new HttpErrorResponse({
          status: 422,
          error: {
            code: 'ORDER_PRODUCT_QUANTITY_LIMIT',
            productId: value,
            maxQuantity: 5,
            requestedQuantity: 6,
          },
        });

        expect(getOrderQuantityIssue(error)).toBeNull();
      },
    );

    it.each(invalidIdentifiers)(
      'should reject a stock limit with a $label variantId',
      ({ value }) => {
        const error = new HttpErrorResponse({
          status: 409,
          error: {
            code: 'ORDER_STOCK_LIMIT',
            productId: 'embroidered-002',
            variantId: value,
            maxQuantity: 3,
          },
        });

        expect(getOrderQuantityIssue(error)).toBeNull();
      },
    );

    it('should accept an explicitly null variant identifier', () => {
      const error = new HttpErrorResponse({
        status: 409,
        error: {
          code: 'ORDER_STOCK_LIMIT',
          productId: 'physical-001',
          variantId: null,
          maxQuantity: 3,
        },
      });

      expect(getOrderQuantityIssue(error)).toEqual({
        kind: 'stock',
        productId: 'physical-001',
        variantId: null,
        maxQuantity: 3,
      });
    });
  });

  describe('invalid responses', () => {
    it.each([
      null,
      undefined,
      new Error('Unexpected error'),
      'Network error',
      { status: 409, error: { code: 'ORDER_STOCK_LIMIT' } },
    ])('should ignore non-HTTP errors: %j', (error) => {
      expect(getOrderQuantityIssue(error)).toBeNull();
    });

    it.each([null, undefined, 'Invalid response', 42, [], {}])(
      'should ignore malformed response bodies: %j',
      (body) => {
        const error = new HttpErrorResponse({
          status: 422,
          error: body,
        });

        expect(getOrderQuantityIssue(error)).toBeNull();
      },
    );

    it.each([
      { status: 422, code: 'ORDER_STOCK_LIMIT' },
      { status: 409, code: 'ORDER_PRODUCT_QUANTITY_LIMIT' },
      { status: 409, code: 'ORDER_TOTAL_QUANTITY_LIMIT' },
      { status: 500, code: 'ORDER_PRODUCT_QUANTITY_LIMIT' },
      { status: 400, code: 'ORDER_TOTAL_QUANTITY_LIMIT' },
      { status: 422, code: 'UNKNOWN_ERROR' },
      { status: 422, code: 'ORDER_PRICE_CHANGED' },
    ])('should ignore error code $code with HTTP status $status', ({ status, code }) => {
      const error = new HttpErrorResponse({
        status,
        error: {
          code,
          productId: 'physical-001',
          maxQuantity: 5,
          requestedQuantity: 6,
        },
      });

      expect(getOrderQuantityIssue(error)).toBeNull();
    });
  });

  const invalidQuantities = [
    { label: 'negative number', value: -1 },
    { label: 'fractional number', value: 6.5 },
    { label: 'numeric string', value: '6' },
    { label: 'null', value: null },
    { label: 'undefined', value: undefined },
    { label: 'NaN', value: Number.NaN },
    { label: 'positive infinity', value: Number.POSITIVE_INFINITY },
    { label: 'negative infinity', value: Number.NEGATIVE_INFINITY },
    { label: 'unsafe integer', value: Number.MAX_SAFE_INTEGER + 1 },
    { label: 'boolean', value: true },
  ];

  it.each(invalidQuantities)('should reject maxQuantity containing a $label', ({ value }) => {
    const error = new HttpErrorResponse({
      status: 409,
      error: {
        code: 'ORDER_STOCK_LIMIT',
        productId: 'physical-001',
        maxQuantity: value,
      },
    });

    expect(getOrderQuantityIssue(error)).toBeNull();
  });

  it.each(invalidQuantities)('should reject requestedQuantity containing a $label', ({ value }) => {
    const error = new HttpErrorResponse({
      status: 422,
      error: {
        code: 'ORDER_PRODUCT_QUANTITY_LIMIT',
        productId: 'physical-001',
        maxQuantity: 5,
        requestedQuantity: value,
      },
    });

    expect(getOrderQuantityIssue(error)).toBeNull();
  });
});
