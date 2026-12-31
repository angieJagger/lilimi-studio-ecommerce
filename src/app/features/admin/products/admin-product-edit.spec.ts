import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, Subject, of, map } from 'rxjs';
import { vi } from 'vitest';
import { getTranslocoTestingModule } from '../../../testing/transloco-testing';
import { AdminProductApiService } from './admin-product-api.service';
import { AdminProductImageApiService } from './admin-product-image-api.service';
import { AdminDigitalProductPackageApiService } from './admin-digital-product-package-api.service';
import { AdminProductEdit } from './admin-product-edit';
import type { AdminProductDetails } from './admin-product.model';

describe('AdminProductEdit', () => {
  let fixture: ComponentFixture<AdminProductEdit>;
  let element: HTMLElement;
  let result: Subject<AdminProductDetails>;
  let saveResult: Subject<AdminProductDetails>;
  let galleryVersion = 0;
  const imageApi = { getImages: vi.fn(), getImageContent: vi.fn() };
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;

  const api = {
    getProduct: vi.fn(),
    saveProduct: vi.fn(),
    updateDigitalPrice: vi.fn(),
    getVariants: vi.fn(),
    getEmbroiderySelections: vi.fn(),
  };

  const packagesApi = {
    getPackages: vi.fn(),
  };

  const product: AdminProductDetails = {
    digitalPriceInGrosz: 2900,
    maxOrderQuantity: null,
    id: 'pattern-001',
    version: 0,
    slug: 'forest-dragon',
    productCode: 'pattern-001',
    productType: 'digital',
    active: true,
    madeToOrder: false,
    personalizationAvailable: false,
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

  function physicalProduct(maxOrderQuantity: number | null): AdminProductDetails {
    return {
      ...product,
      productType: 'physical',
      digitalPriceInGrosz: null,
      stockQuantity: 120,
      maxOrderQuantity,
      physicalConfiguration: {
        category: 'Accessories',
        priceInGrosz: 2900,
        variantAttributes: [],
      },
    };
  }

  beforeEach(async () => {
    result = new Subject<AdminProductDetails>();
    saveResult = new Subject<AdminProductDetails>();
    galleryVersion = 0;
    imageApi.getImages.mockReset();
    imageApi.getImages.mockImplementation(() =>
      of({ productId: product.id, version: galleryVersion, images: [] }),
    );
    params = new BehaviorSubject(convertToParamMap({ id: product.id }));

    api.getProduct.mockReset();
    api.saveProduct.mockReset();
    api.getProduct.mockReturnValue(result.asObservable());
    api.saveProduct.mockImplementation(() =>
      saveResult.pipe(
        map((saved) => {
          galleryVersion = saved.version;
          return {
            product: saved,
            gallery: { productId: saved.id, version: saved.version, images: [] },
          };
        }),
      ),
    );
    api.updateDigitalPrice.mockReset();

    api.getVariants.mockReset();
    api.getVariants.mockReturnValue(
      of({
        items: [],
        page: 0,
        size: 20,
        totalElements: 0,
        totalPages: 0,
      }),
    );

    api.getEmbroiderySelections.mockReset();
    api.getEmbroiderySelections.mockReturnValue(of([]));
    packagesApi.getPackages.mockReset();
    packagesApi.getPackages.mockReturnValue(of([]));

    await TestBed.configureTestingModule({
      imports: [AdminProductEdit, getTranslocoTestingModule()],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { paramMap: params.asObservable() },
        },
        { provide: AdminProductApiService, useValue: api },
        { provide: AdminProductImageApiService, useValue: imageApi },
        {
          provide: AdminDigitalProductPackageApiService,
          useValue: packagesApi,
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(AdminProductEdit);
    element = fixture.nativeElement;

    await fixture.whenStable();
  });

  async function respond(details: AdminProductDetails): Promise<void> {
    galleryVersion = details.version;
    result.next(details);
    result.complete();

    await fixture.whenStable();
  }

  async function fillField(id: string, value: string): Promise<void> {
    const field = element.querySelector<HTMLInputElement | HTMLTextAreaElement>(`#${id}`)!;

    field.value = value;
    field.dispatchEvent(new Event('input', { bubbles: true }));

    await fixture.whenStable();
  }

  async function submitForm(): Promise<void> {
    element
      .querySelector('#product-edit-form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));

    await fixture.whenStable();
  }

  it('should hide the order quantity limit for digital products', async () => {
    await respond(product);

    expect(element.querySelector('#max-order-quantity')).toBeNull();

    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledTimes(1);

    const request = api.saveProduct.mock.calls[0][1];

    expect(request).not.toHaveProperty('maxOrderQuantity');
    expect(request).not.toHaveProperty('resetOrderQuantityLimit');
  });

  it('should display an existing individual order quantity limit', async () => {
    await respond(physicalProduct(30));

    const input = element.querySelector<HTMLInputElement>('#max-order-quantity')!;

    expect(input.value).toBe('30');
  });

  it('should display an empty field when inheriting the default limit', async () => {
    await respond(physicalProduct(null));

    const input = element.querySelector<HTMLInputElement>('#max-order-quantity')!;

    expect(input.value).toBe('');
  });

  it('should submit a changed individual order quantity limit', async () => {
    await respond(physicalProduct(30));

    await fillField('max-order-quantity', '50');
    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledTimes(1);

    const request = api.saveProduct.mock.calls[0][1];

    expect(request.maxOrderQuantity).toBe(50);
    expect(request).not.toHaveProperty('resetOrderQuantityLimit');
  });

  it('should omit unchanged order quantity limit fields', async () => {
    await respond(physicalProduct(30));

    await fillField('product-name-pl', 'Nowa nazwa');
    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledTimes(1);

    const request = api.saveProduct.mock.calls[0][1];

    expect(request).not.toHaveProperty('maxOrderQuantity');
    expect(request).not.toHaveProperty('resetOrderQuantityLimit');
  });

  it('should reset the individual limit when the field is cleared', async () => {
    await respond(physicalProduct(30));

    await fillField('max-order-quantity', '');
    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledTimes(1);

    const request = api.saveProduct.mock.calls[0][1];

    expect(request.resetOrderQuantityLimit).toBe(true);
    expect(request).not.toHaveProperty('maxOrderQuantity');
  });

  it.each(['0', '-1', '1.5', 'abc', '2147483648'])(
    'should reject invalid order quantity limit %s before saving',
    async (value) => {
      await respond(physicalProduct(30));

      await fillField('max-order-quantity', value);
      await submitForm();

      expect(api.saveProduct).not.toHaveBeenCalled();

      const input = element.querySelector<HTMLInputElement>('#max-order-quantity')!;

      expect(input.getAttribute('aria-invalid')).toBe('true');
      expect(element.querySelector('[role="alert"]')?.textContent).toContain(
        'Podaj dodatnią liczbę całkowitą lub pozostaw pole puste.',
      );

      expect(element.querySelector<HTMLFieldSetElement>('.product-edit__fields')!.disabled).toBe(
        false,
      );
    },
  );

  it('should allow correcting an invalid limit without reloading', async () => {
    await respond(physicalProduct(30));

    await fillField('max-order-quantity', '-5');
    await submitForm();

    expect(api.saveProduct).not.toHaveBeenCalled();

    await fillField('max-order-quantity', '40');
    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledExactlyOnceWith(
      product.id,
      expect.objectContaining({ maxOrderQuantity: 40 }),
      [],
    );

    expect(element.querySelector('[role="alert"]')).toBeNull();
  });

  it('should preserve the inherited limit after a successful reset', async () => {
    await respond(physicalProduct(30));

    await fillField('max-order-quantity', '');
    await submitForm();

    saveResult.next({
      ...physicalProduct(null),
      version: 1,
    });
    saveResult.complete();

    await fixture.whenStable();

    saveResult = new Subject<AdminProductDetails>();

    await fillField('product-name-pl', 'Kolejna nazwa');
    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledTimes(2);

    const request = api.saveProduct.mock.calls[1][1];

    expect(request.expectedVersion).toBe(1);
    expect(request).not.toHaveProperty('maxOrderQuantity');
    expect(request).not.toHaveProperty('resetOrderQuantityLimit');
  });

  it('should edit package dimensions and weight together with the physical product', async () => {
    const physical: AdminProductDetails = {
      ...product,
      productType: 'physical',
      digitalPriceInGrosz: null,
      stockQuantity: 4,
      physicalConfiguration: {
        category: 'Accessories',
        priceInGrosz: 2900,
        variantAttributes: [],
        shippingPackage: { lengthCm: 12, widthCm: 6, heightCm: 2, weightKg: 0.08 },
      },
    };
    await respond(physical);
    expect(element.querySelector<HTMLInputElement>('#package-weightKg')!.value).toBe('0.08');

    await fillField('package-lengthCm', '15.5');
    await fillField('package-weightKg', '0.125');
    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledWith(
      product.id,
      expect.objectContaining({
        shippingPackage: { lengthCm: 15.5, widthCm: 6, heightCm: 2, weightKg: 0.125 },
      }),
      [],
    );
  });

  it('should reject a negative package dimension before sending a request', async () => {
    await respond({
      ...product,
      productType: 'physical',
      digitalPriceInGrosz: null,
      stockQuantity: 1,
      physicalConfiguration: { category: null, priceInGrosz: 2900, variantAttributes: [] },
    });
    await fillField('package-lengthCm', '-1');
    await submitForm();
    expect(api.saveProduct).not.toHaveBeenCalled();
  });

  it('should request the product from the route and show loading', () => {
    expect(api.getProduct).toHaveBeenCalledExactlyOnceWith(product.id);
    expect(element.querySelector('output')).not.toBeNull();
    expect(element.querySelector('form')).toBeNull();
  });

  it('should populate both languages and provide a link back', async () => {
    await respond(product);

    expect(element.querySelector<HTMLInputElement>('#product-name-pl')!.value).toBe('Leśny smok');

    expect(element.querySelector<HTMLInputElement>('#product-name-en')!.value).toBe(
      'Forest dragon',
    );

    expect(element.querySelector<HTMLTextAreaElement>('#product-description-pl')!.value).toBe(
      'Cyfrowy wzór haftu.',
    );

    expect(element.querySelector<HTMLTextAreaElement>('#product-description-en')!.value).toBe(
      'A digital embroidery pattern.',
    );

    expect(element.querySelector('a[href="/pl/admin/products"]')).not.toBeNull();

    expect(element.querySelector('[role="alert"]')).toBeNull();
    expect(api.saveProduct).not.toHaveBeenCalled();
  });

  it('should block editing when a translation is missing', async () => {
    await respond({
      ...product,
      translations: product.translations.filter((translation) => translation.language === 'pl'),
    });

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'Brakuje tłumaczenia PL lub EN.',
    );
    expect(element.querySelector('form')).toBeNull();
    expect(api.saveProduct).not.toHaveBeenCalled();
  });

    it('should open an empty digital draft for editing', async () => {
      await respond({
        ...product,
        active: false,
        digitalPriceInGrosz: null,
        translations: [],
      });

      expect(element.querySelector<HTMLInputElement>('#product-name-pl')?.value).toBe('');
      expect(element.querySelector<HTMLInputElement>('#product-name-en')?.value).toBe('');
      expect(element.querySelector<HTMLInputElement>('#product-price')?.value).toBe('');
      expect(element.querySelector('[role="alert"]')).toBeNull();
    });

  it('should show a missing product message', async () => {
    result.error(new HttpErrorResponse({ status: 404 }));

    await fixture.whenStable();

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'Nie znaleziono produktu.',
    );
    expect(element.querySelector('form')).toBeNull();
  });

  it.each([401, 403])('should show a login link for HTTP %s', async (status) => {
    result.error(new HttpErrorResponse({ status }));

    await fixture.whenStable();

    expect(element.querySelector('[role="alert"]')).not.toBeNull();
    expect(element.querySelector('a[href="/pl/account/login"]')).not.toBeNull();
    expect(element.querySelector('form')).toBeNull();
  });

  it('should save both languages with the current version and trimmed values', async () => {
    await respond(product);

    await fillField('product-name-pl', '  Nowa nazwa  ');
    await fillField('product-description-pl', '  Nowy opis.  ');
    await fillField('product-name-en', '  Updated name  ');
    await fillField('product-description-en', '  Updated description.  ');

    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledExactlyOnceWith(
      product.id,
      {
        pl: {
          name: 'Nowa nazwa',
          description: 'Nowy opis.',
        },
        en: {
          name: 'Updated name',
          description: 'Updated description.',
        },
        expectedVersion: product.version,
        digitalPriceInGrosz: 2900,
        details: { entries: [] },
        vatRate: 23,
        images: [],
      },
      [],
    );

    saveResult.next({
      ...product,
      version: product.version + 1,
      translations: [
        {
          language: 'pl',
          name: 'Nowa nazwa',
          description: 'Nowy opis.',
        },
        {
          language: 'en',
          name: 'Updated name',
          description: 'Updated description.',
        },
      ],
    });
    saveResult.complete();

    await fixture.whenStable();

    expect(element.querySelector('.product-edit__success')?.textContent).toContain(
      'Zmiany produktu zostały zapisane.',
    );

    expect(element.querySelector<HTMLInputElement>('#product-name-pl')!.value).toBe('Nowa nazwa');

    expect(element.querySelector('[role="alert"]')).toBeNull();
  });

  it.each([
    ['product-name-pl', ''],
    ['product-name-en', '   '],
    ['product-description-pl', ''],
    ['product-description-en', '   '],
  ])('should reject an empty or blank field: %s', async (id, value) => {
    await respond(product);
    await fillField(id, value);
    await submitForm();

    expect(api.saveProduct).not.toHaveBeenCalled();
    expect(element.querySelector('.form-field__errors')).not.toBeNull();
    expect(document.activeElement?.id).toBe(id);
  });

  it.each([
    ['product-name-pl', 201],
    ['product-name-en', 201],
    ['product-description-pl', 5001],
    ['product-description-en', 5001],
  ])('should reject content exceeding the limit: %s', async (id, length) => {
    await respond(product);
    await fillField(id, 'a'.repeat(length));
    await submitForm();

    expect(api.saveProduct).not.toHaveBeenCalled();
    expect(element.querySelector('.form-field__errors')).not.toBeNull();
  });

  it('should prevent duplicate submissions while saving', async () => {
    await respond(product);

    await submitForm();
    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledTimes(1);

    expect(element.querySelector<HTMLFieldSetElement>('.product-edit__fields')!.disabled).toBe(
      true,
    );

    saveResult.next({
      ...product,
      version: product.version + 1,
    });
    saveResult.complete();

    await fixture.whenStable();

    expect(element.querySelector<HTMLFieldSetElement>('.product-edit__fields')!.disabled).toBe(
      false,
    );
  });
  it.each([
    [409, 'Produkt został zmieniony.'],
    [0, 'Nie udało się potwierdzić zapisu produktu.'],
  ])(
    'should preserve entered content and require reload after HTTP %s',
    async (status, message) => {
      await respond(product);

      await fillField('product-name-pl', 'Moja niezapisana nazwa');
      await submitForm();

      saveResult.error(
        new HttpErrorResponse({
          status,
          error: status === 409 ? { code: 'PRODUCT_VERSION_CONFLICT' } : null,
        }),
      );

      await fixture.whenStable();

      expect(element.querySelector('[role="alert"]')?.textContent).toContain(message);

      expect(element.querySelector<HTMLInputElement>('#product-name-pl')!.value).toBe(
        'Moja niezapisana nazwa',
      );

      expect(element.querySelector<HTMLFieldSetElement>('.product-edit__fields')!.disabled).toBe(
        true,
      );

      await submitForm();

      expect(api.saveProduct).toHaveBeenCalledTimes(1);

      result = new Subject<AdminProductDetails>();
      api.getProduct.mockReturnValue(result.asObservable());

      element.querySelector<HTMLButtonElement>('[data-testid="reload-product"]')!.click();

      await fixture.whenStable();

      expect(api.getProduct).toHaveBeenCalledTimes(2);

      await respond({
        ...product,
        version: product.version + 1,
        translations: product.translations.map((translation) =>
          translation.language === 'pl'
            ? { ...translation, name: 'Nazwa zapisana na serwerze' }
            : translation,
        ),
      });

      expect(element.querySelector('[role="alert"]')).toBeNull();

      expect(element.querySelector<HTMLInputElement>('#product-name-pl')!.value).toBe(
        'Nazwa zapisana na serwerze',
      );

      expect(element.querySelector<HTMLFieldSetElement>('.product-edit__fields')!.disabled).toBe(
        false,
      );
    },
  );

  it('should use the returned version for the next save', async () => {
    await respond(product);
    await submitForm();

    saveResult.next({
      ...product,
      version: product.version + 1,
    });
    saveResult.complete();

    await fixture.whenStable();

    saveResult = new Subject<AdminProductDetails>();
    api.saveProduct.mockImplementation(() =>
      saveResult.pipe(
        map((saved) => {
          galleryVersion = saved.version;
          return {
            product: saved,
            gallery: { productId: saved.id, version: saved.version, images: [] },
          };
        }),
      ),
    );

    await fillField('product-name-pl', 'Kolejna nazwa');
    await submitForm();

    expect(api.saveProduct).toHaveBeenLastCalledWith(
      product.id,
      expect.objectContaining({
        expectedVersion: product.version + 1,
        pl: {
          name: 'Kolejna nazwa',
          description: 'Cyfrowy wzór haftu.',
        },
      }),
      [],
    );

    saveResult.next({
      ...product,
      version: product.version + 2,
      translations: product.translations.map((translation) =>
        translation.language === 'pl' ? { ...translation, name: 'Kolejna nazwa' } : translation,
      ),
    });
    saveResult.complete();

    await fixture.whenStable();
  });

  it.each(['29,90', '29.90'])(
    'should save price %s and translations in one request',
    async (amount) => {
      await respond(product);
      await fillField('product-price', amount);
      await fillField('product-name-en', 'Updated name');
      await submitForm();
      expect(api.saveProduct).toHaveBeenCalledExactlyOnceWith(
        product.id,
        expect.objectContaining({
          digitalPriceInGrosz: 2990,
          en: { name: 'Updated name', description: 'A digital embroidery pattern.' },
        }),
        [],
      );
      expect(api.updateDigitalPrice).not.toHaveBeenCalled();
    },
  );

  it.each(['', '0', '-1', '12.345', 'abc', '21474836.48'])(
    'should reject invalid price %s without saving any part',
    async (amount) => {
      await respond(product);
      await fillField('product-price', amount);
      await submitForm();
      expect(api.saveProduct).not.toHaveBeenCalled();
      expect(element.querySelector('.form-field__errors')).not.toBeNull();
    },
  );

  it('should have one save action and discard all drafts on cancel', async () => {
    await respond(product);
    await fillField('product-price', '35.50');
    await fillField('product-name-en', 'Unsaved name');
    expect(element.querySelectorAll('button[type="submit"]')).toHaveLength(1);
    result = new Subject<AdminProductDetails>();
    api.getProduct.mockReturnValue(result.asObservable());
    element
      .querySelector<HTMLButtonElement>('.product-edit__actions button[type="button"]')!
      .click();
    await fixture.whenStable();
    await respond(product);
    expect(element.querySelector<HTMLInputElement>('#product-name-en')!.value).toBe(
      'Forest dragon',
    );
    expect(element.querySelector<HTMLInputElement>('#product-price')!.value).toBe('29.00');
    expect(api.saveProduct).not.toHaveBeenCalled();
  });

  it.each(['sweatshirt', 'tshirt'] as const)(
    'should update the shared order quantity limit for %s products',
    async (productType) => {
      await respond({
        ...product,
        productType,
        digitalPriceInGrosz: null,
        maxOrderQuantity: 30,
      });

      const input = element.querySelector<HTMLInputElement>('#max-order-quantity')!;

      expect(input.value).toBe('30');
      expect(element.querySelector('app-admin-product-variants')).not.toBeNull();

      await fillField('max-order-quantity', '50');
      await submitForm();

      expect(api.saveProduct).toHaveBeenCalledTimes(1);

      const request = api.saveProduct.mock.calls[0][1];

      expect(request.maxOrderQuantity).toBe(50);
      expect(request).not.toHaveProperty('resetOrderQuantityLimit');
      expect(request).not.toHaveProperty('stockQuantity');
      expect(request).not.toHaveProperty('physicalPriceInGrosz');
    },
  );

  it('should replace the inherited limit with an individual limit', async () => {
    await respond(physicalProduct(null));

    await fillField('max-order-quantity', '25');
    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledTimes(1);

    const request = api.saveProduct.mock.calls[0][1];

    expect(request.maxOrderQuantity).toBe(25);
    expect(request).not.toHaveProperty('resetOrderQuantityLimit');
  });

  it('should preserve inheritance when the limit remains blank', async () => {
    await respond(physicalProduct(null));

    await fillField('product-name-pl', 'Zmieniona nazwa');
    await submitForm();

    expect(api.saveProduct).toHaveBeenCalledTimes(1);

    const request = api.saveProduct.mock.calls[0][1];

    expect(request).not.toHaveProperty('maxOrderQuantity');
    expect(request).not.toHaveProperty('resetOrderQuantityLimit');
  });

  it('should omit the digital price for garments', async () => {
    await respond({ ...product, productType: 'sweatshirt', digitalPriceInGrosz: null });
    expect(element.querySelector('#product-price')).toBeNull();
    await submitForm();
    expect(api.saveProduct).toHaveBeenCalledWith(
      product.id,
      expect.objectContaining({ digitalPriceInGrosz: null }),
      [],
    );
  });

  it('should block the shared save while the gallery is unavailable', async () => {
    imageApi.getImages.mockReturnValue(new Subject().asObservable());
    await respond(product);
    await submitForm();
    expect(api.saveProduct).not.toHaveBeenCalled();
    expect(
      element.querySelector<HTMLButtonElement>('.product-edit__actions button[type="submit"]')!
        .disabled,
    ).toBe(true);
  });
});
