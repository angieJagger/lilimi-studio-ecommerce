import { ComponentFixture, TestBed } from '@angular/core/testing';
import { SweatshirtConfigurator } from './sweatshirt-configurator';
import { provideRouter } from '@angular/router';
import { getTranslocoTestingModule } from '../../../testing/transloco-testing';
import {
  createSweatshirtVariantsMock,
  provideSweatshirtVariantsTesting,
  testSweatshirtVariants,
} from '../../../testing/sweatshirt-variants-testing';
import { provideProductCatalogTesting, testCatalogProducts } from '../../../testing/product-catalog-testing';
import { SweatshirtVariantsService } from '../sweatshirt-variants.service';
import { CartService } from '../../cart/cart.service';
import { vi } from 'vitest';
import { of, Subject, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { ProductApiService } from '../product-api.service';
import { MAX_CART_ITEM_QUANTITY } from '../../cart/cart-item.model';
import { getCartItemKey } from '../../cart/cart-item-key';
import type { QuantityLimit } from '../quantity-limit.model';

describe('SweatshirtConfigurator', () => {
  let component: SweatshirtConfigurator;
  let fixture: ComponentFixture<SweatshirtConfigurator>;

  beforeEach(async () => {
    localStorage.removeItem('lilimi.cart.v1');
    localStorage.removeItem('lilimi.cart.sweatshirts.v1');
    await TestBed.configureTestingModule({
      imports: [SweatshirtConfigurator, getTranslocoTestingModule()],
      providers: [
        provideSweatshirtVariantsTesting(),
        provideRouter([]),
        { provide: ProductApiService, useValue: { checkQuantity: vi.fn(() => of(null)) } },
        provideProductCatalogTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(SweatshirtConfigurator);
    component = fixture.componentInstance;
     const sweatshirt = testCatalogProducts.find(
       (product) =>
         product.category === 'embroidered-products' && product.productType === 'sweatshirt',
     );
     fixture.componentRef.setInput('product', sweatshirt);
    await fixture.whenStable();
  });

  afterEach(() => {
    localStorage.removeItem('lilimi.cart.v1');
    localStorage.removeItem('lilimi.cart.sweatshirts.v1');
  });

  async function selectMediumSize(): Promise<HTMLButtonElement> {
  const element = fixture.nativeElement as HTMLElement;
  const sizeSelect = element.querySelector<HTMLSelectElement>(
    '#sweatshirt-size',
  )!;

  sizeSelect.value = 'M';
  sizeSelect.dispatchEvent(new Event('change'));

  fixture.detectChanges();
  await fixture.whenStable();

  return element.querySelector<HTMLButtonElement>(
    '.configurator__actions button',
  )!;
}

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should use the selected pattern options and price when adding to the cart', async () => {
    const variants = TestBed.inject(SweatshirtVariantsService) as unknown as ReturnType<
      typeof createSweatshirtVariantsMock
    >;
    const cart = TestBed.inject(CartService);
    const element = fixture.nativeElement as HTMLElement;

    variants.state.set({
      status: 'ready',
      variants: [
        ...testSweatshirtVariants,
        {
          ...testSweatshirtVariants[0]!,
          id: 'test-second-pattern-women-s',
          patternId: 'pattern-002',
          embroideryOptionId: 'medium-sleeve',
          size: 'S',
          priceInGrosz: 18900,
        },
      ],
    });
    await fixture.whenStable();

    const patternSelect = element.querySelector<HTMLSelectElement>('#sweatshirt-pattern')!;
    patternSelect.value = 'pattern-002';
    patternSelect.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    const sizeSelect = element.querySelector<HTMLSelectElement>('#sweatshirt-size')!;
    expect(Array.from(sizeSelect.options, (option) => option.value)).toEqual(['', 'S']);

    sizeSelect.value = 'S';
    sizeSelect.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    expect(element.querySelector('.configurator__price')?.textContent).toContain('189');

    const addButton = element.querySelector<HTMLButtonElement>('.configurator__actions button')!;
    addButton.click();

    expect(cart.sweatshirts()).toMatchObject([
      {
        patternId: 'pattern-002',
        configuration: { size: 'S', embroideryOptionId: 'medium-sleeve' },
        quantity: 1,
      },
    ]);
    expect(cart.subtotalInGrosz()).toBe(18900);
  });

  it('should include other sizes in the product quantity limit', async () => {
    const cart = TestBed.inject(CartService);
    const api = TestBed.inject(ProductApiService);
    const product = component.product();
    const addButton = await selectMediumSize();

    expect(
      cart.addSweatshirt(product.id, 'pattern-001', {
        fit: 'women',
        size: 'L',
        color: 'black',
        embroideryOptionId: 'small-front',
      }),
    ).toBe(true);

    cart.updateSweatshirtQuantity(getCartItemKey(cart.sweatshirts()[0]!), 12);

    await fixture.whenStable();

    addButton.click();
    await fixture.whenStable();

    expect(api.checkQuantity).toHaveBeenCalledExactlyOnceWith(
      product.slug,
      1,
      'test-women-m-black-small',
      12,
    );

    expect(cart.sweatshirts()).toHaveLength(2);
  });

  it('should share stock across different embroidery patterns', async () => {
    const cart = TestBed.inject(CartService);
    const api = TestBed.inject(ProductApiService);
    const product = component.product();

    const variants = TestBed.inject(SweatshirtVariantsService) as unknown as ReturnType<
      typeof createSweatshirtVariantsMock
    >;

    variants.state.set({
      status: 'ready',
      variants: [
        ...testSweatshirtVariants,
        {
          ...testSweatshirtVariants[0]!,
          id: 'test-second-pattern-women-m',
          patternId: 'pattern-002',
        },
      ],
    });

    await fixture.whenStable();

    const addButton = await selectMediumSize();

    expect(
      cart.addSweatshirt(product.id, 'pattern-002', {
        fit: 'women',
        size: 'M',
        color: 'black',
        embroideryOptionId: 'small-front',
      }),
    ).toBe(true);

    cart.updateSweatshirtQuantity(getCartItemKey(cart.sweatshirts()[0]!), 5);

    await fixture.whenStable();

    addButton.click();
    await fixture.whenStable();

    expect(api.checkQuantity).toHaveBeenCalledExactlyOnceWith(
      product.slug,
      6,
      'test-women-m-black-small',
      0,
    );
  });

  it('should ignore a successful stock check after the cart changes', async () => {
    const cart = TestBed.inject(CartService);
    const api = TestBed.inject(ProductApiService);
    const product = component.product();
    const response = new Subject<QuantityLimit | null>();

    vi.mocked(api.checkQuantity).mockReturnValueOnce(response.asObservable());

    const addButton = await selectMediumSize();

    addButton.click();
    await fixture.whenStable();

    expect(addButton.disabled).toBe(true);

    expect(
      cart.addSweatshirt(product.id, 'pattern-001', {
        fit: 'women',
        size: 'L',
        color: 'black',
        embroideryOptionId: 'small-front',
      }),
    ).toBe(true);

    response.next(null);
    response.complete();

    await fixture.whenStable();

    expect(cart.sweatshirts()).toHaveLength(1);
    expect(cart.sweatshirts()[0]?.configuration.size).toBe('L');
    expect(addButton.disabled).toBe(false);

    const element = fixture.nativeElement as HTMLElement;

    expect(element.textContent).toContain('Nie udało się sprawdzić dostępności. Spróbuj ponownie.');
  });

  it.each([
    {
      reason: 'PRODUCT_LIMIT',
      message:
        'W jednym zamówieniu możesz kupić maksymalnie 5 szt. tego produktu łącznie, niezależnie od wariantu.',
    },
    {
      reason: 'INSUFFICIENT_STOCK',
      message: 'Tego produktu możesz teraz zamówić maksymalnie 2 szt.',
    },
  ] as const)(
    'should display correct feedback for $reason across different sizes',
    async ({ reason, message }) => {
      const cart = TestBed.inject(CartService);
      const api = TestBed.inject(ProductApiService);
      const product = component.product();
      const element = fixture.nativeElement as HTMLElement;
      const addButton = await selectMediumSize();

      for (const size of ['M', 'L'] as const) {
        expect(
          cart.addSweatshirt(product.id, 'pattern-001', {
            fit: 'women',
            size,
            color: 'black',
            embroideryOptionId: 'small-front',
          }),
        ).toBe(true);
      }

      const medium = cart.sweatshirts().find((item) => item.configuration.size === 'M')!;

      const large = cart.sweatshirts().find((item) => item.configuration.size === 'L')!;

      cart.updateSweatshirtQuantity(getCartItemKey(medium), 2);
      cart.updateSweatshirtQuantity(getCartItemKey(large), 3);

      await fixture.whenStable();

      vi.mocked(api.checkQuantity).mockReturnValueOnce(of({ maxQuantity: 2, reason }));

      addButton.click();
      await fixture.whenStable();

      expect(api.checkQuantity).toHaveBeenCalledExactlyOnceWith(
        product.slug,
        3,
        'test-women-m-black-small',
        3,
      );

      expect(element.querySelector('[role="alert"]')?.textContent?.trim()).toBe(message);

      expect(element.querySelector('.configurator__unavailable')).toBeNull();
      expect(addButton.disabled).toBe(true);
      expect(cart.sweatshirts()).toHaveLength(2);

      expect(cart.sweatshirts().find((item) => item.configuration.size === 'M')?.quantity).toBe(2);

      expect(cart.sweatshirts().find((item) => item.configuration.size === 'L')?.quantity).toBe(3);
    },
  );

  it.each(['OUT_OF_STOCK', 'NOT_FOUND'] as const)(
    'should mark the selected variant unavailable for %s',
    async (scenario) => {
      const cart = TestBed.inject(CartService);
      const api = TestBed.inject(ProductApiService);
      const element = fixture.nativeElement as HTMLElement;
      const addButton = await selectMediumSize();

      vi.mocked(api.checkQuantity).mockReturnValueOnce(
        scenario === 'NOT_FOUND'
          ? throwError(() => new HttpErrorResponse({ status: 404 }))
          : of({
              maxQuantity: 0,
              reason: 'INSUFFICIENT_STOCK' as const,
            }),
      );

      addButton.click();
      await fixture.whenStable();

      const unavailable = element.querySelector('.configurator__unavailable');

      expect(unavailable?.textContent?.trim()).toBe('Wybrany wariant jest chwilowo niedostępny.');

      expect(element.querySelector('[role="alert"]')).toBeNull();
      expect(addButton.disabled).toBe(true);
      expect(cart.sweatshirts()).toHaveLength(0);
      expect(api.checkQuantity).toHaveBeenCalledTimes(1);

      const sizeSelect = element.querySelector<HTMLSelectElement>('#sweatshirt-size')!;

      sizeSelect.value = 'L';
      sizeSelect.dispatchEvent(new Event('change'));

      fixture.detectChanges();
      await fixture.whenStable();

      expect(element.querySelector('.configurator__unavailable')).toBeNull();
      expect(element.querySelector('[role="alert"]')).toBeNull();
      expect(addButton.disabled).toBe(false);

      vi.mocked(api.checkQuantity).mockReturnValueOnce(of(null));

      addButton.click();
      await fixture.whenStable();

      expect(api.checkQuantity).toHaveBeenCalledTimes(2);
      expect(api.checkQuantity).toHaveBeenLastCalledWith(
        component.product().slug,
        1,
        'test-women-l-black-small',
        0,
      );

      expect(cart.sweatshirts()).toHaveLength(1);
      expect(cart.sweatshirts()[0]?.configuration.size).toBe('L');
    },
  );

  it.each([0, 500, 503])(
    'should preserve the selected configuration and allow retry after stock check fails with status %i',
    async (status) => {
      const cart = TestBed.inject(CartService);
      const api = TestBed.inject(ProductApiService);
      const element = fixture.nativeElement as HTMLElement;
      const addButton = await selectMediumSize();

      vi.mocked(api.checkQuantity).mockReturnValueOnce(
        throwError(() => new HttpErrorResponse({ status })),
      );

      addButton.click();
      await fixture.whenStable();

      expect(element.querySelector('[role="alert"]')?.textContent?.trim()).toBe(
        'Nie udało się sprawdzić dostępności. Spróbuj ponownie.',
      );

      expect(element.querySelector('.configurator__unavailable')).toBeNull();
      expect(addButton.disabled).toBe(false);
      expect(cart.sweatshirts()).toHaveLength(0);

      const sizeSelect = element.querySelector<HTMLSelectElement>('#sweatshirt-size')!;

      expect(sizeSelect.value).toBe('M');

      vi.mocked(api.checkQuantity).mockReturnValueOnce(of(null));

      addButton.click();
      await fixture.whenStable();

      expect(api.checkQuantity).toHaveBeenCalledTimes(2);
      expect(element.querySelector('[role="alert"]')).toBeNull();
      expect(element.querySelector('.configurator__unavailable')).toBeNull();

      expect(cart.sweatshirts()).toMatchObject([
        {
          configuration: {
            fit: 'women',
            size: 'M',
            color: 'black',
            embroideryOptionId: 'small-front',
          },
          quantity: 1,
        },
      ]);
    },
  );

  it('should allow adding again after another variant is removed', async () => {
    const cart = TestBed.inject(CartService);
    const api = TestBed.inject(ProductApiService);
    const product = component.product();

    const addButton = await selectMediumSize();

    expect(
      cart.addSweatshirt(product.id, 'pattern-001', {
        fit: 'women',
        size: 'L',
        color: 'black',
        embroideryOptionId: 'small-front',
      }),
    ).toBe(true);

    await fixture.whenStable();

    vi.mocked(api.checkQuantity).mockReturnValueOnce(
      of({ maxQuantity: 0, reason: 'PRODUCT_LIMIT' as const }),
    );

    addButton.click();
    await fixture.whenStable();

    expect(addButton.disabled).toBe(true);
    expect(cart.sweatshirts()).toHaveLength(1);

    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('.configurator__unavailable')).toBeNull();

    expect(element.querySelector('[role="alert"]')?.textContent?.trim()).toBe(
      'Pozostałe warianty tego produktu wyczerpują już limit na jedno zamówienie.',
    );

    cart.removeSweatshirt(getCartItemKey(cart.sweatshirts()[0]!));

    await fixture.whenStable();

    expect(addButton.disabled).toBe(false);
    expect(element.querySelector('[role="alert"]')).toBeNull();

    addButton.click();
    await fixture.whenStable();

    expect(cart.sweatshirts()).toHaveLength(1);
    expect(cart.sweatshirts()[0]?.configuration.size).toBe('M');
  });

  it('should block adding at the limit and allow it after reducing quantity', async () => {
    const cart = TestBed.inject(CartService);
    const element = fixture.nativeElement as HTMLElement;
    const sizeSelect = element.querySelectorAll('select')[1]!;
    const addButton = element.querySelector<HTMLButtonElement>('.configurator__actions button')!;

    sizeSelect.value = 'M';
    sizeSelect.dispatchEvent(new Event('change'));

    fixture.detectChanges();
    await fixture.whenStable();

    addButton.click();
    await fixture.whenStable();

    expect(cart.sweatshirts()).toHaveLength(1);

    const key = getCartItemKey(cart.sweatshirts()[0]!);

    cart.updateSweatshirtQuantity(key, MAX_CART_ITEM_QUANTITY);
    await fixture.whenStable();

    expect(addButton.disabled).toBe(true);
    expect(element.textContent).toContain(
      `W koszyku jest już maksymalna liczba sztuk tej konfiguracji: ${MAX_CART_ITEM_QUANTITY}.`,
    );

    cart.updateSweatshirtQuantity(key, MAX_CART_ITEM_QUANTITY - 1);
    await fixture.whenStable();

    expect(addButton.disabled).toBe(false);

    addButton.click();
    await fixture.whenStable();

    expect(cart.sweatshirts()[0]?.quantity).toBe(MAX_CART_ITEM_QUANTITY);
    expect(addButton.disabled).toBe(true);
  });

    it('should require a size before allowing the product to be added', async () => {
      const element: HTMLElement = fixture.nativeElement;
      const selects = element.querySelectorAll('select');
      const sizeSelect = selects[1]!;
      const addButton = element.querySelector<HTMLButtonElement>('.configurator__actions button')!;

      expect(addButton.disabled).toBe(true);

      const availableSizes = Array.from(sizeSelect.options)
        .map((option) => option.value)
        .filter((value) => value !== '');

      expect(availableSizes).toEqual(['M', 'L']);

      sizeSelect.value = 'M';
      sizeSelect.dispatchEvent(new Event('change'));
      fixture.detectChanges();
      await fixture.whenStable();

      expect(addButton.disabled).toBe(false);
      expect(element.querySelector('.configurator__price')?.textContent).toContain('149');
    });

    it('should reset the size and update available options when the fit changes', async () => {
      const element: HTMLElement = fixture.nativeElement;
      const selects = element.querySelectorAll('select');
      const fitSelect = selects[0]!;
      const sizeSelect = selects[1]!;
      const embroiderySelect = selects[3]!;
      const addButton = element.querySelector<HTMLButtonElement>('.configurator__actions button')!;

      sizeSelect.value = 'M';
      sizeSelect.dispatchEvent(new Event('change'));
      fixture.detectChanges();
      await fixture.whenStable();

      expect(addButton.disabled).toBe(false);

      fitSelect.value = 'children';
      fitSelect.dispatchEvent(new Event('change'));
      fixture.detectChanges();
      await fixture.whenStable();

      expect(sizeSelect.value).toBe('');
      expect(addButton.disabled).toBe(true);

      const availableSizes = Array.from(sizeSelect.options)
        .map((option) => option.value)
        .filter((value) => value !== '');

      expect(availableSizes).toEqual(['92']);
      expect(embroiderySelect.value).toBe('large-back');

      sizeSelect.value = '92';
      sizeSelect.dispatchEvent(new Event('change'));
      fixture.detectChanges();
      await fixture.whenStable();

      expect(addButton.disabled).toBe(false);
    });

      it('should preserve size when changing embroidery and colour and add the selected variant', async () => {
        const variants = TestBed.inject(SweatshirtVariantsService) as unknown as ReturnType<
          typeof createSweatshirtVariantsMock
        >;

        const largeVariant = {
          ...testSweatshirtVariants[0]!,
          id: 'test-women-m-black-large',
          embroideryOptionId: 'large-back' as const,
          widthMm: 200,
          heightMm: 200,
          placement: 'back' as const,
          priceInGrosz: 16900,
        };

        variants.state.set({
          status: 'ready',
          variants: [
            largeVariant,
            ...testSweatshirtVariants,
            {
              ...largeVariant,
              id: 'test-women-m-white-large',
              color: 'white',
            },
          ],
        });

        fixture.detectChanges();
        await fixture.whenStable();

        const element: HTMLElement = fixture.nativeElement;
        const selects = element.querySelectorAll('select');
        const sizeSelect = selects[1]!;
        const colorSelect = selects[2]!;
        const embroiderySelect = selects[3]!;
        const addButton = element.querySelector<HTMLButtonElement>(
          '.configurator__actions button',
        )!;

        async function select(control: HTMLSelectElement, value: string): Promise<void> {
          control.value = value;
          control.dispatchEvent(new Event('change'));
          fixture.detectChanges();
          await fixture.whenStable();
        }

        // The displayed default must match the selected small embroidery,
        // even when the API returns the large option first.
        expect(embroiderySelect.value).toBe('small-front');

        await select(sizeSelect, 'M');

        expect(element.querySelector('.configurator__price')?.textContent).toContain('149');

        await select(embroiderySelect, 'large-back');

        expect(sizeSelect.value).toBe('M');
        expect(addButton.disabled).toBe(false);
        expect(element.querySelector('.configurator__price')?.textContent).toContain('169');

        await select(colorSelect, 'white');

        expect(sizeSelect.value).toBe('M');
        expect(embroiderySelect.value).toBe('large-back');
        expect(addButton.disabled).toBe(false);
        expect(element.querySelector('.configurator__price')?.textContent).toContain('169');

        const cart = TestBed.inject(CartService);
        const addSweatshirt = vi.spyOn(cart, 'addSweatshirt');

        addButton.click();

        expect(addSweatshirt).toHaveBeenCalledExactlyOnceWith('embroidered-002', 'pattern-001', {
          fit: 'women',
          size: 'M',
          color: 'white',
          embroideryOptionId: 'large-back',
        });
      });
});
