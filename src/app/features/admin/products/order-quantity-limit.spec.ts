import { parseOrderQuantityLimit } from './order-quantity-limit';

describe('parseOrderQuantityLimit', () => {
  it.each(['', ' ', '   ', '\t'])(
    'should inherit the default limit for blank input %j',
    (input) => {
      expect(parseOrderQuantityLimit(input)).toEqual({
        valid: true,
        value: null,
      });
    },
  );

  it.each([
    ['1', 1],
    ['30', 30],
    ['100', 100],
    ['500', 500],
    ['1000', 1000],
    [' 25 ', 25],
    ['003', 3],
    ['2147483647', 2_147_483_647],
  ] as const)('should accept %s as a positive integer', (input, expected) => {
    expect(parseOrderQuantityLimit(input)).toEqual({
      valid: true,
      value: expected,
    });
  });

  it.each([
    '0',
    '000',
    '-1',
    '+5',
    '1.5',
    '1,5',
    '1e3',
    '0x10',
    'abc',
    '12abc',
    '1 000',
    'NaN',
    'Infinity',
    '2147483648',
    '999999999999999999999',
  ])('should reject invalid input %j', (input) => {
    expect(parseOrderQuantityLimit(input)).toEqual({
      valid: false,
    });
  });
});
