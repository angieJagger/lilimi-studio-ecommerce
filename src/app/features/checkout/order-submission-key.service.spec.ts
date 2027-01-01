import { vi } from 'vitest';
import { OrderSubmissionKeyService } from './order-submission-key.service';
import type { CreateOrderRequest } from './order.model';

describe('OrderSubmissionKeyService', () => {
  const firstKey = '7c82dd0f-9289-4a9e-bf58-05b415d6da48';
  const secondKey = '43c5fc12-5ed2-49d0-bbaa-dc237a908c93';

  const request: CreateOrderRequest = {
    language: 'pl',
    contact: {
      fullName: 'Test Customer',
      email: 'customer@example.com',
    },
    delivery: {
      kind: 'digital',
    },
    items: [
      {
        kind: 'digital',
        productId: 'pattern-001',
        quantity: 1,
      },
    ],
  };

  const physicalRequest = (options: Record<string, string>, quantity = 1): CreateOrderRequest => ({
    ...request,
    delivery: {
      kind: 'courier',
      methodId: 'dpd-courier',
      address: {
        addressLine1: 'Testowa 10',
        postalCode: '65-001',
        city: 'Zielona Góra',
        countryCode: 'PL',
      },
    },
    items: [
      {
        kind: 'physical',
        productId: 'physical-001',
        options,
        quantity,
      },
    ],
  });

  let storage: Map<string, string>;

  const digest = vi.fn();
  const randomUUID = vi.fn();
  const getItem = vi.fn();
  const setItem = vi.fn();

  beforeEach(() => {
    storage = new Map();

    digest.mockReset();
    digest.mockResolvedValue(new Uint8Array(32).fill(1).buffer);

    randomUUID.mockReset();
    randomUUID.mockReturnValueOnce(firstKey).mockReturnValue(secondKey);

    getItem.mockReset();
    getItem.mockImplementation((key: string) => storage.get(key) ?? null);

    setItem.mockReset();
    setItem.mockImplementation((key: string, value: string) => {
      storage.set(key, value);
    });

    vi.stubGlobal('crypto', {
      randomUUID,
      subtle: { digest },
    });

    vi.stubGlobal('sessionStorage', {
      getItem,
      setItem,
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('should reuse a key for the same request', async () => {
    const service = new OrderSubmissionKeyService();

    const first = await service.getKey(request);
    const second = await service.getKey(request);

    expect(first).toBe(firstKey);
    expect(second).toBe(first);
    expect(randomUUID).toHaveBeenCalledTimes(1);
  });

  it('should produce the same hash input regardless of physical option order', async () => {
    const service = new OrderSubmissionKeyService();

    await service.getKey(physicalRequest({ Color: 'Green', Size: 'M' }));
    await service.getKey(physicalRequest({ Size: 'M', Color: 'Green' }));

    expect(digest).toHaveBeenCalledTimes(2);
    expect(digest.mock.calls[0][1]).toEqual(digest.mock.calls[1][1]);
  });

  it('should recover the key in a new service instance', async () => {
    const firstService = new OrderSubmissionKeyService();
    const first = await firstService.getKey(request);

    const restoredService = new OrderSubmissionKeyService();
    const restored = await restoredService.getKey(request);

    expect(restored).toBe(first);
    expect(randomUUID).toHaveBeenCalledTimes(1);
  });

  it('should create a new key when the request signature changes', async () => {
    digest
      .mockResolvedValueOnce(new Uint8Array(32).fill(1).buffer)
      .mockResolvedValueOnce(new Uint8Array(32).fill(2).buffer);

    const service = new OrderSubmissionKeyService();

    const first = await service.getKey(request);

    const second = await service.getKey({
      ...request,
      contact: {
        ...request.contact,
        email: 'different@example.com',
      },
    });

    expect(first).toBe(firstKey);
    expect(second).toBe(secondKey);
    expect(second).not.toBe(first);
  });

  it('should rotate the submission key after a quantity change and reuse it for an unchanged retry', async () => {
    digest
      .mockResolvedValueOnce(new Uint8Array(32).fill(1).buffer)
      .mockResolvedValueOnce(new Uint8Array(32).fill(2).buffer)
      .mockResolvedValueOnce(new Uint8Array(32).fill(2).buffer);

    const service = new OrderSubmissionKeyService();
    const options = { Color: 'Green', Size: 'M' };

    const originalKey = await service.getKey(physicalRequest(options, 3));
    const correctedKey = await service.getKey(physicalRequest(options, 2));
    const retryKey = await service.getKey(physicalRequest(options, 2));

    expect(digest).toHaveBeenCalledTimes(3);
    expect(digest.mock.calls[0][1]).not.toEqual(digest.mock.calls[1][1]);
    expect(digest.mock.calls[1][1]).toEqual(digest.mock.calls[2][1]);

    expect(originalKey).toBe(firstKey);
    expect(correctedKey).toBe(secondKey);
    expect(correctedKey).not.toBe(originalKey);
    expect(retryKey).toBe(correctedKey);

    expect(randomUUID).toHaveBeenCalledTimes(2);
  });

  it('should ignore malformed stored data', async () => {
    storage.set('lilimi.pending-order-submission', '{broken-json');

    const service = new OrderSubmissionKeyService();

    expect(await service.getKey(request)).toBe(firstKey);
  });

  it('should preserve the in-memory key when storage is blocked', async () => {
    getItem.mockImplementation(() => {
      throw new Error('Storage blocked');
    });

    setItem.mockImplementation(() => {
      throw new Error('Storage blocked');
    });

    const service = new OrderSubmissionKeyService();

    const first = await service.getKey(request);
    const second = await service.getKey(request);

    expect(second).toBe(first);
    expect(randomUUID).toHaveBeenCalledTimes(1);
  });

  it('should create a new key after a confirmed order', async () => {
    const service = new OrderSubmissionKeyService();

    const first = await service.getKey(request);
    service.markCompleted(first);

    const next = await service.getKey(request);

    expect(next).toBe(secondKey);
    expect(next).not.toBe(first);
  });

  it('should remember completion in a new service instance', async () => {
    const firstService = new OrderSubmissionKeyService();

    const first = await firstService.getKey(request);
    firstService.markCompleted(first);

    const restoredService = new OrderSubmissionKeyService();
    const next = await restoredService.getKey(request);

    expect(next).toBe(secondKey);
    expect(next).not.toBe(first);
  });

  it('should produce different hash inputs when a physical option value changes', async () => {
    const service = new OrderSubmissionKeyService();

    await service.getKey(physicalRequest({ Color: 'Green', Size: 'M' }));
    await service.getKey(physicalRequest({ Color: 'Green', Size: 'S' }));

    expect(digest).toHaveBeenCalledTimes(2);
    expect(digest.mock.calls[0][1]).not.toEqual(digest.mock.calls[1][1]);
  });

  it('should recover a legacy submission key without a hash version', async () => {
    const legacyRequest = physicalRequest({
      Size: 'M',
      Color: 'Green',
    });

    const legacyBytes = new TextEncoder().encode(JSON.stringify(legacyRequest));

    storage.set(
      'lilimi.pending-order-submission',
      JSON.stringify({
        key: firstKey,
        signature: '01'.repeat(32),
        completed: false,
      }),
    );

    digest.mockImplementation(async (_algorithm: string, bytes: Uint8Array) => {
      const matchesLegacy =
        new TextDecoder().decode(bytes) === new TextDecoder().decode(legacyBytes);

      return new Uint8Array(32).fill(matchesLegacy ? 1 : 2).buffer;
    });

    const service = new OrderSubmissionKeyService();

    const recoveredKey = await service.getKey(legacyRequest);

    expect(recoveredKey).toBe(firstKey);
    expect(randomUUID).not.toHaveBeenCalled();
  });

  it('should store the current hash version for new submissions', async () => {
    const service = new OrderSubmissionKeyService();

    await service.getKey(request);

    const stored = JSON.parse(storage.get('lilimi.pending-order-submission')!);

    expect(stored.hashVersion).toBe(2);
  });

  it('should reuse the same key for concurrent identical requests', async () => {
    const service = new OrderSubmissionKeyService();

    const [first, second] = await Promise.all([service.getKey(request), service.getKey(request)]);

    expect(first).toBe(firstKey);
    expect(second).toBe(first);
    expect(randomUUID).toHaveBeenCalledTimes(1);
  });

  it('should create only one new key for concurrent requests replacing a legacy submission', async () => {
    storage.set(
      'lilimi.pending-order-submission',
      JSON.stringify({
        key: secondKey,
        signature: '02'.repeat(32),
        completed: false,
      }),
    );

    const service = new OrderSubmissionKeyService();

    const [first, second] = await Promise.all([service.getKey(request), service.getKey(request)]);

    expect(first).toBe(firstKey);
    expect(second).toBe(first);
    expect(randomUUID).toHaveBeenCalledTimes(1);

    const stored = JSON.parse(storage.get('lilimi.pending-order-submission')!);

    expect(stored.hashVersion).toBe(2);
    expect(stored.key).toBe(firstKey);
  });
});
