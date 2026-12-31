import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { API_BASE_URL } from '../../../core/api/api-base-url';
import { AdminProductApiService } from './admin-product-api.service';
import type {
  AdminProductPage,
  AdminProductSummary,
  AdminProductDetails,
  UpdateProductTranslationsRequest,
  AdminGarmentVariant,
  AdminGarmentVariantPage,
} from './admin-product.model';

describe('AdminProductApiService', () => {
  let service: AdminProductApiService;
  let http: HttpTestingController;

  const page: AdminProductPage = {
    items: [
      {
        id: 'pattern-001',
        version: 0,
        slug: 'forest-dragon',
        productCode: 'pattern-001',
        productType: 'digital',
        active: false,
        madeToOrder: false,
        personalizationAvailable: false,
      },
    ],
    page: 0,
    size: 20,
    totalElements: 1,
    totalPages: 1,
  };

  const details: AdminProductDetails = {
    ...page.items[0],
    digitalPriceInGrosz: 2900,
    maxOrderQuantity: null,
    translations: [
      {
        language: 'en',
        name: 'Forest dragon',
        description: 'A digital embroidery pattern.',
      },
      {
        language: 'pl',
        name: 'Leśny smok',
        description: 'Cyfrowy wzór haftu.',
      },
    ],
  };

  const translationRequest: UpdateProductTranslationsRequest = {
    pl: {
      name: 'Nowa polska nazwa',
      description: 'Nowy polski opis.',
    },
    en: {
      name: 'Updated English name',
      description: 'Updated English description.',
    },
    expectedVersion: details.version,
  };

  const variant: AdminGarmentVariant = {
    id: '00000000-0000-0000-0000-000000000001',
    version: 2,
    stockVersion: 4,
    productId: 'embroidered-002',
    patternId: 'pattern-001',
    embroideryOptionId: 'small-front',
    fit: 'women',
    size: 'M',
    color: 'navy',
    priceInGrosz: 14900,
    currency: 'PLN',
    active: true,
  };

  const variantPage: AdminGarmentVariantPage = {
    items: [variant],
    page: 0,
    size: 20,
    totalElements: 1,
    totalPages: 1,
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: API_BASE_URL, useValue: '/api' },
      ],
    });

    service = TestBed.inject(AdminProductApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
  });

  it('should request the default page and return inactive products', () => {
    let result: AdminProductPage | undefined;

    service.getProducts().subscribe((response) => {
      result = response;
    });

    const pending = http.expectOne('/api/admin/products?page=0&size=20');

    expect(pending.request.method).toBe('GET');

    pending.flush(page);

    expect(result).toEqual(page);
    expect(result?.items[0].active).toBe(false);
  });

  it('should request the selected page and size', () => {
    service.getProducts(2, 10).subscribe();

    const pending = http.expectOne('/api/admin/products?page=2&size=10');

    expect(pending.request.method).toBe('GET');

    pending.flush({
      ...page,
      page: 2,
      size: 10,
    });
  });

  it.each([401, 403, 503])('should propagate HTTP %s without retrying automatically', (status) => {
    let receivedError: HttpErrorResponse | undefined;

    service.getProducts().subscribe({
      error: (error: HttpErrorResponse) => {
        receivedError = error;
      },
    });

    const url = '/api/admin/products?page=0&size=20';

    http.expectOne(url).flush(null, {
      status,
      statusText: 'Request failed',
    });

    expect(receivedError?.status).toBe(status);

    http.expectNone(url);
  });

  it('should initialize CSRF before changing product visibility', () => {
    const product = page.items[0];
    const request = {
      active: true,
      expectedVersion: product.version,
    };

    const updated: AdminProductSummary = {
      ...product,
      active: true,
      version: product.version + 1,
    };

    let result: AdminProductSummary | undefined;

    service.changeVisibility(product.id, request).subscribe((response) => {
      result = response;
    });

    const url = `/api/admin/products/${product.id}/visibility`;
    const csrfRequest = http.expectOne('/api/auth/csrf');

    expect(csrfRequest.request.method).toBe('GET');
    http.expectNone(url);

    csrfRequest.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    const pending = http.expectOne(url);

    expect(pending.request.method).toBe('PATCH');
    expect(pending.request.body).toEqual(request);

    pending.flush(updated);

    expect(result).toEqual(updated);
  });

  it('should propagate a version conflict without retrying', () => {
    const product = page.items[0];
    let receivedError: HttpErrorResponse | undefined;

    service
      .changeVisibility(product.id, {
        active: true,
        expectedVersion: product.version,
      })
      .subscribe({
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

    http.expectOne('/api/auth/csrf').flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    const url = `/api/admin/products/${product.id}/visibility`;

    http
      .expectOne(url)
      .flush({ code: 'PRODUCT_VERSION_CONFLICT' }, { status: 409, statusText: 'Conflict' });

    expect(receivedError?.status).toBe(409);
    expect(receivedError?.error.code).toBe('PRODUCT_VERSION_CONFLICT');

    http.expectNone(url);
    http.expectNone('/api/auth/csrf');
  });

  it('should not update visibility when CSRF initialization fails', () => {
    const product = page.items[0];
    let receivedError: HttpErrorResponse | undefined;

    service
      .changeVisibility(product.id, {
        active: true,
        expectedVersion: product.version,
      })
      .subscribe({
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

    http.expectOne('/api/auth/csrf').flush(null, {
      status: 503,
      statusText: 'Service Unavailable',
    });

    expect(receivedError?.status).toBe(503);

    http.expectNone(`/api/admin/products/${product.id}/visibility`);
  });
  it('should request product details with both translations', () => {
    let result: AdminProductDetails | undefined;

    service.getProduct(details.id).subscribe((response) => {
      result = response;
    });

    const pending = http.expectOne(`/api/admin/products/${details.id}`);

    expect(pending.request.method).toBe('GET');

    pending.flush(details);

    expect(result).toEqual(details);
  });

  it('should initialize CSRF before saving both translations', () => {
    const updated: AdminProductDetails = {
      ...details,
      version: details.version + 1,
      translations: [
        { language: 'en', ...translationRequest.en },
        { language: 'pl', ...translationRequest.pl },
      ],
    };

    let result: AdminProductDetails | undefined;

    service.updateTranslations(details.id, translationRequest).subscribe((response) => {
      result = response;
    });

    const url = `/api/admin/products/${details.id}/translations`;
    const csrfRequest = http.expectOne('/api/auth/csrf');

    expect(csrfRequest.request.method).toBe('GET');
    http.expectNone(url);

    csrfRequest.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    const pending = http.expectOne(url);

    expect(pending.request.method).toBe('PATCH');
    expect(pending.request.body).toEqual(translationRequest);

    pending.flush(updated);

    expect(result).toEqual(updated);
  });

  it('should propagate a translation version conflict without retrying', () => {
    let receivedError: HttpErrorResponse | undefined;

    service.updateTranslations(details.id, translationRequest).subscribe({
      error: (error: HttpErrorResponse) => {
        receivedError = error;
      },
    });

    http.expectOne('/api/auth/csrf').flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    const url = `/api/admin/products/${details.id}/translations`;

    http
      .expectOne(url)
      .flush({ code: 'PRODUCT_VERSION_CONFLICT' }, { status: 409, statusText: 'Conflict' });

    expect(receivedError?.status).toBe(409);
    expect(receivedError?.error.code).toBe('PRODUCT_VERSION_CONFLICT');

    http.expectNone(url);
  });

  it('should not save translations when CSRF initialization fails', () => {
    let receivedError: HttpErrorResponse | undefined;

    service.updateTranslations(details.id, translationRequest).subscribe({
      error: (error: HttpErrorResponse) => {
        receivedError = error;
      },
    });

    http.expectOne('/api/auth/csrf').flush(null, {
      status: 503,
      statusText: 'Service Unavailable',
    });

    expect(receivedError?.status).toBe(503);

    http.expectNone(`/api/admin/products/${details.id}/translations`);
  });

  it('should initialize CSRF before saving a digital price', () => {
    const request = {
      priceInGrosz: 3550,
      expectedVersion: details.version,
    };

    const updated: AdminProductDetails = {
      ...details,
      version: details.version + 1,
      digitalPriceInGrosz: 3550,
    };

    let result: AdminProductDetails | undefined;

    service.updateDigitalPrice(details.id, request).subscribe((response) => {
      result = response;
    });

    const url = `/api/admin/products/${details.id}/digital-price`;
    const csrfRequest = http.expectOne('/api/auth/csrf');

    expect(csrfRequest.request.method).toBe('GET');
    http.expectNone(url);

    csrfRequest.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    const pending = http.expectOne(url);

    expect(pending.request.method).toBe('PATCH');
    expect(pending.request.body).toEqual(request);

    pending.flush(updated);

    expect(result).toEqual(updated);
  });

  it('should propagate a price version conflict without retrying', () => {
    let receivedError: HttpErrorResponse | undefined;

    service
      .updateDigitalPrice(details.id, {
        priceInGrosz: 3550,
        expectedVersion: details.version,
      })
      .subscribe({
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

    http.expectOne('/api/auth/csrf').flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    const url = `/api/admin/products/${details.id}/digital-price`;

    http
      .expectOne(url)
      .flush({ code: 'PRODUCT_VERSION_CONFLICT' }, { status: 409, statusText: 'Conflict' });

    expect(receivedError?.status).toBe(409);
    expect(receivedError?.error.code).toBe('PRODUCT_VERSION_CONFLICT');

    http.expectNone(url);
    http.expectNone('/api/auth/csrf');
  });

  it('should not save a price when CSRF initialization fails', () => {
    let receivedError: HttpErrorResponse | undefined;

    service
      .updateDigitalPrice(details.id, {
        priceInGrosz: 3550,
        expectedVersion: details.version,
      })
      .subscribe({
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

    http.expectOne('/api/auth/csrf').flush(null, {
      status: 503,
      statusText: 'Service Unavailable',
    });

    expect(receivedError?.status).toBe(503);

    http.expectNone(`/api/admin/products/${details.id}/digital-price`);
  });

  it('should request the default variant page', () => {
    let result: AdminGarmentVariantPage | undefined;

    service.getVariants(variant.productId).subscribe((response) => {
      result = response;
    });

    const pending = http.expectOne('/api/admin/products/embroidered-002/variants?page=0&size=20');

    expect(pending.request.method).toBe('GET');

    pending.flush(variantPage);

    expect(result).toEqual(variantPage);
  });

  it('should request the selected variant page and size', () => {
    service.getVariants(variant.productId, 2, 10).subscribe();

    const pending = http.expectOne('/api/admin/products/embroidered-002/variants?page=2&size=10');

    expect(pending.request.method).toBe('GET');

    pending.flush({
      ...variantPage,
      page: 2,
      size: 10,
    });
  });

  it('should initialize CSRF before updating a variant', () => {
    const request = {
      priceInGrosz: 18990,
      active: false,
      expectedVersion: variant.version,
    };

    const updated: AdminGarmentVariant = {
      ...variant,
      priceInGrosz: 18990,
      active: false,
      version: variant.version + 1,
    };

    let result: AdminGarmentVariant | undefined;

    service.updateVariant(variant.productId, variant.id, request).subscribe((response) => {
      result = response;
    });

    const url = `/api/admin/products/${variant.productId}/variants/${variant.id}`;

    const csrfRequest = http.expectOne('/api/auth/csrf');

    expect(csrfRequest.request.method).toBe('GET');
    http.expectNone(url);

    csrfRequest.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    const pending = http.expectOne(url);

    expect(pending.request.method).toBe('PATCH');
    expect(pending.request.body).toEqual(request);

    pending.flush(updated);

    expect(result).toEqual(updated);
  });

  it('should propagate a variant conflict without retrying', () => {
    let receivedError: HttpErrorResponse | undefined;

    service
      .updateVariant(variant.productId, variant.id, {
        priceInGrosz: 18990,
        active: false,
        expectedVersion: variant.version,
      })
      .subscribe({
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

    http.expectOne('/api/auth/csrf').flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    const url = `/api/admin/products/${variant.productId}/variants/${variant.id}`;

    http
      .expectOne(url)
      .flush({ code: 'GARMENT_VARIANT_VERSION_CONFLICT' }, { status: 409, statusText: 'Conflict' });

    expect(receivedError?.status).toBe(409);
    expect(receivedError?.error.code).toBe('GARMENT_VARIANT_VERSION_CONFLICT');

    http.expectNone(url);
    http.expectNone('/api/auth/csrf');
  });

  it('should not update a variant when CSRF initialization fails', () => {
    let receivedError: HttpErrorResponse | undefined;

    service
      .updateVariant(variant.productId, variant.id, {
        priceInGrosz: 18990,
        active: false,
        expectedVersion: variant.version,
      })
      .subscribe({
        error: (error: HttpErrorResponse) => {
          receivedError = error;
        },
      });

    http.expectOne('/api/auth/csrf').flush(null, {
      status: 503,
      statusText: 'Service Unavailable',
    });

    expect(receivedError?.status).toBe(503);

    http.expectNone(`/api/admin/products/${variant.productId}/variants/${variant.id}`);
  });

  it('should save the complete product in one multipart request after CSRF', async () => {
    const request = {
      expectedVersion: 0,
      pl: { name: 'PL name', description: 'PL description' },
      en: { name: 'EN name', description: 'EN description' },
      digitalPriceInGrosz: 3500,
      images: [{ id: null, fileIndex: 0, altPl: '', altEn: '', primaryImage: true }],
    };
    const file = new File(['image'], 'new.png', { type: 'image/png' });
    let result: unknown;
    service.saveProduct('product/name', request, [file]).subscribe((value) => (result = value));
    const url = '/api/admin/products/product%2Fname/edit';
    http.expectNone(url);
    http.expectOne('/api/auth/csrf').flush(null, { status: 204, statusText: 'No Content' });
    const pending = http.expectOne(url);
    expect(pending.request.method).toBe('POST');
    expect(pending.request.headers.has('Content-Type')).toBe(false);
    const body = pending.request.body as FormData;
    expect(body.getAll('files')).toHaveLength(1);
    const blob = body.get('metadata') as Blob;
    expect(blob.type).toBe('application/json');
    const metadata = new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result));
      reader.onerror = () => reject(reader.error);
      reader.readAsText(blob);
    });
    pending.flush({
      product: details,
      gallery: { productId: details.id, version: details.version, images: [] },
    });
    expect(result).toEqual(expect.objectContaining({ product: details }));
    expect(JSON.parse(await metadata)).toEqual(request);
  });
});
