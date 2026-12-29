import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { API_BASE_URL } from '../../core/api/api-base-url';
import type { GarmentVariantApiResponse } from './garment-variant-api.model';
import { SweatshirtVariantsService } from './sweatshirt-variants.service';

describe('SweatshirtVariantsService', () => {
  let service: SweatshirtVariantsService;
  let http: HttpTestingController;

  const variant: GarmentVariantApiResponse = {
    id: 'variant-001',
    patternId: 'pattern-001',
    fit: 'women',
    size: 'M',
    color: 'black',
    embroideryOptionId: 'small-chest',
    widthMm: 100,
    heightMm: 100,
    placement: 'chest',
    priceInGrosz: 23900,
    currency: 'PLN',
    available: true,
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: API_BASE_URL, useValue: '/test-api' },
      ],
    });

    service = TestBed.inject(SweatshirtVariantsService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  it('should return undefined for an unknown product source', () => {
    expect(service.findSource('unknown')).toBeUndefined();

    http.expectNone('/test-api/products/unknown/variants');
  });

  it('should start in the loading state', () => {
    const source = service.forProduct('sweatshirt');

    expect(source.state()).toEqual({ status: 'loading' });
    expect(source.variants()).toEqual([]);

    http.expectOne('/test-api/products/sweatshirt/variants').flush([]);
  });

  it('should load product variants', () => {
    const source = service.forProduct('sweatshirt');

    http.expectOne('/test-api/products/sweatshirt/variants').flush([variant]);

    expect(source.state()).toEqual({
      status: 'ready',
      variants: [variant],
    });

    expect(source.variants()).toEqual([variant]);
  });

  it('should handle an empty variant list', () => {
    const source = service.forProduct('sweatshirt');

    http.expectOne('/test-api/products/sweatshirt/variants').flush([]);

    expect(source.state()).toEqual({
      status: 'ready',
      variants: [],
    });

    expect(source.variants()).toEqual([]);
  });

  it('should reuse an existing source without another HTTP request', () => {
    const firstSource = service.forProduct('sweatshirt');

    http.expectOne('/test-api/products/sweatshirt/variants').flush([variant]);

    const secondSource = service.forProduct('sweatshirt');

    expect(secondSource).toBe(firstSource);
    expect(service.findSource('sweatshirt')).toBe(firstSource);

    http.expectNone('/test-api/products/sweatshirt/variants');
  });

  it('should share a pending request for the same product', () => {
    const firstSource = service.forProduct('sweatshirt');
    const secondSource = service.forProduct('sweatshirt');

    expect(firstSource).toBe(secondSource);

    http.expectOne('/test-api/products/sweatshirt/variants').flush([variant]);

    expect(firstSource.variants()).toEqual([variant]);
    expect(secondSource.variants()).toEqual([variant]);
  });

  it('should maintain independent sources for different products', () => {
    const firstSource = service.forProduct('black-sweatshirt');
    const secondSource = service.forProduct('white-sweatshirt');

    const whiteVariant: GarmentVariantApiResponse = {
      ...variant,
      id: 'variant-002',
      color: 'white',
    };

    http.expectOne('/test-api/products/black-sweatshirt/variants')
      .flush([variant]);

    http.expectOne('/test-api/products/white-sweatshirt/variants')
      .flush([whiteVariant]);

    expect(firstSource).not.toBe(secondSource);
    expect(firstSource.variants()).toEqual([variant]);
    expect(secondSource.variants()).toEqual([whiteVariant]);

    firstSource.reload();

    expect(firstSource.state().status).toBe('loading');
    expect(secondSource.state().status).toBe('ready');
    expect(secondSource.variants()).toEqual([whiteVariant]);

    http.expectOne('/test-api/products/black-sweatshirt/variants')
      .flush([variant]);

    http.expectNone('/test-api/products/white-sweatshirt/variants');
  });

  it('should enter the error state when loading fails', () => {
    const source = service.forProduct('sweatshirt');

    http.expectOne('/test-api/products/sweatshirt/variants').flush(null, {
      status: 500,
      statusText: 'Internal Server Error',
    });

    expect(source.state()).toEqual({ status: 'error' });
    expect(source.variants()).toEqual([]);
  });

  it('should recover after a failed request', () => {
    const source = service.forProduct('sweatshirt');

    http.expectOne('/test-api/products/sweatshirt/variants').flush(null, {
      status: 503,
      statusText: 'Service Unavailable',
    });

    expect(source.state().status).toBe('error');

    source.reload();

    expect(source.state().status).toBe('loading');

    http.expectOne('/test-api/products/sweatshirt/variants').flush([variant]);

    expect(source.state().status).toBe('ready');
    expect(source.variants()).toEqual([variant]);
  });

  it('should replace previous variants after reload', () => {
    const source = service.forProduct('sweatshirt');

    http.expectOne('/test-api/products/sweatshirt/variants').flush([variant]);

    source.reload();

    const updatedVariant = {
      ...variant,
      priceInGrosz: 25900,
      available: false,
    };

    http.expectOne('/test-api/products/sweatshirt/variants')
      .flush([updatedVariant]);

    expect(source.variants()).toEqual([updatedVariant]);
  });

  it('should cancel a pending request when reloading', () => {
    const source = service.forProduct('sweatshirt');

    const firstRequest = http.expectOne(
      '/test-api/products/sweatshirt/variants',
    );

    source.reload();

    expect(firstRequest.cancelled).toBe(true);

    http.expectOne('/test-api/products/sweatshirt/variants').flush([variant]);

    expect(source.state().status).toBe('ready');
  });

  it('should enter the error state after a ten-second timeout', () => {
    vi.useFakeTimers();

    const source = service.forProduct('sweatshirt');

    const request = http.expectOne(
      '/test-api/products/sweatshirt/variants',
    );

    vi.advanceTimersByTime(9999);

    expect(source.state().status).toBe('loading');

    vi.advanceTimersByTime(1);

    expect(source.state().status).toBe('error');
    expect(request.cancelled).toBe(true);
    expect(source.variants()).toEqual([]);
  });
});
