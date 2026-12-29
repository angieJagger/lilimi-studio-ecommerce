import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { API_BASE_URL } from '../../core/api/api-base-url';
import type { ProductApiResponse } from './product-api.model';
import { ProductCatalogService } from './product-catalog.service';

describe('ProductCatalogService', () => {
  let http: HttpTestingController;

  const product: ProductApiResponse = {
    id: 'pattern-001',
    slug: 'forest-dragon',
    productType: 'digital',
    name: {
      pl: 'Leśny smok',
      en: 'Forest dragon',
    },
    description: {
      pl: 'Cyfrowy wzór haftu.',
      en: 'Digital embroidery pattern.',
    },
    priceInGrosz: 2900,
    priceType: 'fixed',
    currency: 'PLN',
    fileFormats: ['PES', 'DST'],
    madeToOrder: false,
    personalizationAvailable: false,
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: API_BASE_URL, useValue: '/test-api' },
      ],
    });

    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  it('should start in the loading state', () => {
    const service = TestBed.inject(ProductCatalogService);

    expect(service.state()).toEqual({ status: 'loading' });
    expect(service.products()).toEqual([]);
    expect(service.productsById().size).toBe(0);

    http.expectOne('/test-api/products').flush([]);
  });

  it('should load and map products automatically', () => {
    const service = TestBed.inject(ProductCatalogService);

    http.expectOne('/test-api/products').flush([product]);

    expect(service.state().status).toBe('ready');
    expect(service.products()).toHaveLength(1);
    expect(service.products()[0]).toMatchObject({
      id: 'pattern-001',
      category: 'embroidery-patterns',
      priceInGrosz: 2900,
    });
  });

  it('should index products by their identifiers', () => {
    const service = TestBed.inject(ProductCatalogService);

    http.expectOne('/test-api/products').flush([
      product,
      {
        ...product,
        id: 'pattern-002',
        slug: 'floral-monogram',
      },
    ]);

    expect(service.productsById().size).toBe(2);

    expect(service.productsById().get('pattern-001')?.slug).toBe('forest-dragon');

    expect(service.productsById().get('pattern-002')?.slug).toBe('floral-monogram');
  });

  it('should return undefined for an unknown product identifier', () => {
    const service = TestBed.inject(ProductCatalogService);

    http.expectOne('/test-api/products').flush([product]);

    expect(service.productsById().get('unknown')).toBeUndefined();
  });

  it('should handle an empty catalog', () => {
    const service = TestBed.inject(ProductCatalogService);

    http.expectOne('/test-api/products').flush([]);

    expect(service.state()).toEqual({
      status: 'ready',
      products: [],
    });

    expect(service.products()).toEqual([]);
    expect(service.productsById().size).toBe(0);
  });

  it('should enter the error state when loading fails', () => {
    const service = TestBed.inject(ProductCatalogService);

    http.expectOne('/test-api/products').flush(null, {
      status: 500,
      statusText: 'Internal Server Error',
    });

    expect(service.state()).toEqual({ status: 'error' });
    expect(service.products()).toEqual([]);
    expect(service.productsById().size).toBe(0);
  });

  it('should refresh products after reload', () => {
    const service = TestBed.inject(ProductCatalogService);

    http.expectOne('/test-api/products').flush([product]);

    expect(service.products()[0].priceInGrosz).toBe(2900);

    service.reload();

    expect(service.state().status).toBe('loading');

    http.expectOne('/test-api/products').flush([{ ...product, priceInGrosz: 3900 }]);

    expect(service.state().status).toBe('ready');
    expect(service.products()[0].priceInGrosz).toBe(3900);
  });

  it('should recover after a failed request', () => {
    const service = TestBed.inject(ProductCatalogService);

    http.expectOne('/test-api/products').flush(null, {
      status: 503,
      statusText: 'Service Unavailable',
    });

    expect(service.state().status).toBe('error');

    service.reload();

    expect(service.state().status).toBe('loading');

    http.expectOne('/test-api/products').flush([product]);

    expect(service.state().status).toBe('ready');
    expect(service.products()).toHaveLength(1);
  });

  it('should cancel a pending request when reloading', () => {
    const service = TestBed.inject(ProductCatalogService);

    const firstRequest = http.expectOne('/test-api/products');

    service.reload();

    expect(firstRequest.cancelled).toBe(true);

    const secondRequest = http.expectOne('/test-api/products');

    secondRequest.flush([product]);

    expect(service.state().status).toBe('ready');
    expect(service.products()).toHaveLength(1);
  });

  it('should enter the error state after a ten-second timeout', () => {
    vi.useFakeTimers();

    const service = TestBed.inject(ProductCatalogService);

    const request = http.expectOne('/test-api/products');

    vi.advanceTimersByTime(9999);

    expect(service.state().status).toBe('loading');

    vi.advanceTimersByTime(1);

    expect(service.state().status).toBe('error');
    expect(request.cancelled).toBe(true);
    expect(service.products()).toEqual([]);
  });
});
