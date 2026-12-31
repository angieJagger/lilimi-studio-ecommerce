import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { API_BASE_URL } from '../../core/api/api-base-url';
import type { GarmentVariantApiResponse } from './garment-variant-api.model';
import type { ProductApiResponse } from './product-api.model';
import { ProductApiService } from './product-api.service';

describe('ProductApiService', () => {
  let service: ProductApiService;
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

    service = TestBed.inject(ProductApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
  });

  it('should fetch all products', async () => {
    const result = firstValueFrom(service.getProducts());

    const request = http.expectOne('/test-api/products');

    expect(request.request.method).toBe('GET');

    request.flush([product]);

    expect(await result).toEqual([product]);
  });

  it('should return an empty product list', async () => {
    const result = firstValueFrom(service.getProducts());

    const request = http.expectOne('/test-api/products');

    request.flush([]);

    expect(await result).toEqual([]);
  });

  it('should fetch a product by slug', async () => {
    const result = firstValueFrom(service.getProduct('forest-dragon'));

    const request = http.expectOne('/test-api/products/forest-dragon');

    expect(request.request.method).toBe('GET');

    request.flush(product);

    expect(await result).toEqual(product);
  });

  it('should encode special characters in product slugs', async () => {
    const result = firstValueFrom(service.getProduct('haft / smok'));

    const request = http.expectOne('/test-api/products/haft%20%2F%20smok');

    request.flush(product);

    expect(await result).toEqual(product);
  });

  it('should fetch garment variants', async () => {
    const result = firstValueFrom(service.getVariants('sweatshirt'));

    const request = http.expectOne('/test-api/products/sweatshirt/variants');

    expect(request.request.method).toBe('GET');

    request.flush([variant]);

    expect(await result).toEqual([variant]);
  });

  it('should check quantity without a variant', async () => {
    const result = firstValueFrom(service.checkQuantity('keyring', 6));

    const request = http.expectOne(
      (req) => req.url === '/test-api/products/keyring/quantity-check',
    );

    expect(request.request.method).toBe('GET');
    expect(request.request.params.get('quantity')).toBe('6');
    expect(request.request.params.has('variantId')).toBe(false);
    expect(request.request.params.has('otherStockQuantity')).toBe(false);
    expect(request.request.transferCache).toBe(false);

    request.flush({ maxQuantity: 5, reason: 'PRODUCT_LIMIT' });

    expect(await result).toEqual({ maxQuantity: 5, reason: 'PRODUCT_LIMIT' });
  });

  it('should check quantity for a selected variant', async () => {
    const result = firstValueFrom(service.checkQuantity('sweatshirt', 5, 'variant-001'));

    const request = http.expectOne(
      (req) => req.url === '/test-api/products/sweatshirt/quantity-check',
    );

    expect(request.request.params.get('quantity')).toBe('5');
    expect(request.request.params.get('variantId')).toBe('variant-001');
    expect(request.request.params.has('otherStockQuantity')).toBe(false);
    expect(request.request.transferCache).toBe(false);

    request.flush({ maxQuantity: 4, reason: 'INSUFFICIENT_STOCK' });

    expect(await result).toEqual({ maxQuantity: 4, reason: 'INSUFFICIENT_STOCK' });
  });

  it('should include quantities from other stock variants', async () => {
    const result = firstValueFrom(service.checkQuantity('sweatshirt', 6, 'variant-001', 25));

    const request = http.expectOne(
      (req) => req.url === '/test-api/products/sweatshirt/quantity-check',
    );

    expect(request.request.method).toBe('GET');
    expect(request.request.params.get('quantity')).toBe('6');
    expect(request.request.params.get('variantId')).toBe('variant-001');
    expect(request.request.params.get('otherStockQuantity')).toBe('25');
    expect(request.request.transferCache).toBe(false);

    request.flush({ maxQuantity: 5, reason: 'PRODUCT_LIMIT' });

    expect(await result).toEqual({ maxQuantity: 5, reason: 'PRODUCT_LIMIT' });
  });

  it('should omit zero quantity from other stock variants', async () => {
    const result = firstValueFrom(service.checkQuantity('sweatshirt', 1, 'variant-001', 0));

    const request = http.expectOne(
      (req) => req.url === '/test-api/products/sweatshirt/quantity-check',
    );

    expect(request.request.params.has('otherStockQuantity')).toBe(false);
    expect(request.request.params.get('variantId')).toBe('variant-001');

    request.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    expect(await result).toBeNull();
  });

  it('should preserve a zero remaining quantity limit', async () => {
    const result = firstValueFrom(service.checkQuantity('sweatshirt', 1, 'variant-001', 30));

    const request = http.expectOne(
      (req) => req.url === '/test-api/products/sweatshirt/quantity-check',
    );

    request.flush({ maxQuantity: 0, reason: 'PRODUCT_LIMIT' });

    expect(await result).toEqual({ maxQuantity: 0, reason: 'PRODUCT_LIMIT' });
  });

  it('should handle a null quantity response', async () => {
    const result = firstValueFrom(service.checkQuantity('forest-dragon', 1));

    const request = http.expectOne(
      (req) => req.url === '/test-api/products/forest-dragon/quantity-check',
    );

    request.flush(null);

    expect(await result).toBeNull();
  });

  it('should propagate a product not found error', async () => {
    const result = firstValueFrom(service.getProduct('missing-product'));

    const request = http.expectOne('/test-api/products/missing-product');

    request.flush(null, {
      status: 404,
      statusText: 'Not Found',
    });

    await expect(result).rejects.toBeInstanceOf(HttpErrorResponse);
    await expect(result).rejects.toMatchObject({ status: 404 });
  });
});
