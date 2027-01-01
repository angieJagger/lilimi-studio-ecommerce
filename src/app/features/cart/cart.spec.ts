import { CartService } from './cart.service';
import { ProductCatalogService } from '../products/product-catalog.service';
import { createProductCatalogMock } from '../../testing/product-catalog-testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Cart } from './cart';
import { provideRouter } from '@angular/router';
import { getTranslocoTestingModule } from '../../testing/transloco-testing';
import {
  createSweatshirtVariantsMock,
  provideSweatshirtVariantsTesting,
  testSweatshirtVariants,
} from '../../testing/sweatshirt-variants-testing';
import { SweatshirtVariantsService } from '../products/sweatshirt-variants.service';
import { provideProductCatalogTesting } from '../../testing/product-catalog-testing';
import { MAX_CART_ITEM_QUANTITY } from './cart-item.model';
import { getCartItemKey } from './cart-item-key';
import { ProductApiService } from '../products/product-api.service';
import { NEVER, of, Subject, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import type { QuantityLimit } from '../products/quantity-limit.model';
import type { EmbroideredProduct } from '../products/product.model';
import { vi } from 'vitest';
import { TranslocoService } from '@jsverse/transloco';

describe('Cart', () => {
  let component: Cart;
  let fixture: ComponentFixture<Cart>;

  const productApi = { checkQuantity: vi.fn() };

  beforeEach(async () => {
    productApi.checkQuantity.mockReset();
    productApi.checkQuantity.mockReturnValue(of(null));
    await TestBed.configureTestingModule({
      imports: [Cart, getTranslocoTestingModule()],
      providers: [
        provideRouter([]),
        { provide: ProductApiService, useValue: productApi },
        provideSweatshirtVariantsTesting(),
        provideProductCatalogTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(Cart);
    component = fixture.componentInstance;
    await fixture.whenStable();

    TestBed.inject(CartService).clear();
    await fixture.whenStable();
  });

  it('should display the primary product image in the cart', async () => {
    const catalog = TestBed.inject(ProductCatalogService) as unknown as ReturnType<typeof createProductCatalogMock>;
    const product = catalog.products().find((item) => item.id === 'pattern-001');
    if (!product || product.category !== 'embroidery-patterns') throw new Error('Missing test pattern');
    const updated = {
      ...product,
      images: [
        { id: 'secondary', width: 400, height: 400, primaryImage: false, alt: { pl: 'Drugie', en: 'Second' }, version: 1 },
        { id: 'primary', width: 400, height: 400, primaryImage: true, alt: { pl: 'Smok', en: 'Dragon' }, version: 2 },
      ],
    };
    catalog.state.set({ status: 'ready', products: catalog.products().map((item) => item.id === product.id ? updated : item) });
    TestBed.inject(CartService).addPattern(updated);
    await fixture.whenStable();
    const image = fixture.nativeElement.querySelector('.cart__media img') as HTMLImageElement;
    expect(image.getAttribute('src')).toContain('/forest-dragon/images/primary/content?v=2');
  });
  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should show the available maximum only after a quantity change exceeds stock', async () => {
    const cart = TestBed.inject(CartService);
    cart.addSweatshirt('embroidered-002', 'pattern-001', {
      fit: 'women',
      size: 'M',
      color: 'black',
      embroideryOptionId: 'small-front',
    });
    await fixture.whenStable();

    const element = fixture.nativeElement as HTMLElement;
    const input = element.querySelector<HTMLInputElement>('.cart__quantity-controls input')!;
    expect(productApi.checkQuantity).not.toHaveBeenCalled();
    expect(element.querySelector('[role="alert"]')).toBeNull();

    productApi.checkQuantity.mockReturnValueOnce(of({ maxQuantity: 4, reason: 'INSUFFICIENT_STOCK' as const }));
    input.value = '6';
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    expect(productApi.checkQuantity).toHaveBeenCalledWith(
      'embroidered-sweatshirt',
      7,
      'test-women-m-black-small',
      0,
    );
    expect(element.querySelector('[role="alert"]')?.textContent).toContain('maksymalnie 4 szt.');
    expect(cart.sweatshirts()[0]?.quantity).toBe(1);
    expect(input.value).toBe('1');

    productApi.checkQuantity.mockReturnValueOnce(of({ maxQuantity: 4, reason: 'INSUFFICIENT_STOCK' as const }));
    input.value = '4';
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    expect(element.querySelector('[role="alert"]')).toBeNull();
    expect(cart.sweatshirts()[0]?.quantity).toBe(4);
    const increase = element.querySelectorAll<HTMLButtonElement>('.cart__quantity-controls button')[1]!;
    expect(increase.disabled).toBe(true);
  });

  it('should include quantities of other sizes when checking the product limit', async () => {
    const cart = TestBed.inject(CartService);

    cart.addSweatshirt('embroidered-002', 'pattern-001', {
      fit: 'women',
      size: 'M',
      color: 'black',
      embroideryOptionId: 'small-front',
    });

    cart.addSweatshirt('embroidered-002', 'pattern-001', {
      fit: 'women',
      size: 'L',
      color: 'black',
      embroideryOptionId: 'small-front',
    });

    const otherItem = cart.sweatshirts().find((item) => item.configuration.size === 'L')!;

    cart.updateSweatshirtQuantity(getCartItemKey(otherItem), 3);

    await fixture.whenStable();

    const element = fixture.nativeElement as HTMLElement;
    const inputs = element.querySelectorAll<HTMLInputElement>('.cart__quantity-controls input');

    const input = Array.from(inputs).find((field) => field.value === '1')!;

    input.value = '2';
    input.dispatchEvent(new Event('change'));

    await fixture.whenStable();

    expect(productApi.checkQuantity).toHaveBeenCalledExactlyOnceWith(
      'embroidered-sweatshirt',
      3,
      'test-women-m-black-small',
      3,
    );
  });

  describe('quantity checks across embroidery options sharing stock', () => {
    let cart: CartService;
    let element: HTMLElement;
    let smallInput: HTMLInputElement;
    let largeInput: HTMLInputElement;

    beforeEach(async () => {
      const variants = TestBed.inject(SweatshirtVariantsService) as unknown as ReturnType<
        typeof createSweatshirtVariantsMock
      >;

      const baseVariant = testSweatshirtVariants.find(
        (variant) => variant.id === 'test-women-m-black-small',
      )!;

      variants.state.set({
        status: 'ready',
        variants: [
          ...testSweatshirtVariants,
          {
            ...baseVariant,
            id: 'test-women-m-black-large',
            embroideryOptionId: 'large-back',
            widthMm: 200,
            heightMm: 200,
            placement: 'back',
          },
        ],
      });

      cart = TestBed.inject(CartService);

      for (const embroideryOptionId of ['small-front', 'large-back'] as const) {
        cart.addSweatshirt('embroidered-002', 'pattern-001', {
          fit: 'women',
          size: 'M',
          color: 'black',
          embroideryOptionId,
        });
      }

      const largeItem = cart
        .sweatshirts()
        .find((item) => item.configuration.embroideryOptionId === 'large-back')!;

      cart.updateSweatshirtQuantity(getCartItemKey(largeItem), 3);

      await fixture.whenStable();

      element = fixture.nativeElement as HTMLElement;

      const inputs = Array.from(
        element.querySelectorAll<HTMLInputElement>('.cart__quantity-controls input'),
      );

      smallInput = inputs.find((field) => field.value === '1')!;
      largeInput = inputs.find((field) => field.value === '3')!;
    });

    function increaseButtons(): HTMLButtonElement[] {
      return Array.from(
        element.querySelectorAll<HTMLButtonElement>('.cart__quantity-controls button:last-child'),
      );
    }

    async function changeSmallEmbroideryQuantity(
      quantity: number,
      availableStock = 5,
    ): Promise<void> {
      productApi.checkQuantity.mockReturnValueOnce(
        of({
          maxQuantity: availableStock,
          reason: 'INSUFFICIENT_STOCK' as const,
        }),
      );

      smallInput.value = String(quantity);
      smallInput.dispatchEvent(new Event('change'));

      await fixture.whenStable();
    }

    it('should combine quantities and disable both increase buttons at the shared stock limit', async () => {
      await changeSmallEmbroideryQuantity(2);

      expect(productApi.checkQuantity).toHaveBeenCalledExactlyOnceWith(
        'embroidered-sweatshirt',
        6,
        'test-women-m-black-small',
        0,
      );

      expect(cart.sweatshirts()).toHaveLength(2);
      expect(smallInput.value).toBe('2');
      expect(largeInput.value).toBe('3');

      const buttons = increaseButtons();

      expect(buttons).toHaveLength(2);

      for (const button of buttons) {
        expect(button.disabled).toBe(true);
      }

      expect(element.querySelector('[role="alert"]')).toBeNull();
    });

    it('should enable both increase buttons when another embroidery option releases stock', async () => {
      await changeSmallEmbroideryQuantity(2);

      const decrease =
        largeInput.parentElement!.querySelector<HTMLButtonElement>('button:first-child')!;

      decrease.click();

      await fixture.whenStable();

      expect(largeInput.value).toBe('2');
      expect(smallInput.value).toBe('2');

      const buttons = increaseButtons();

      expect(buttons).toHaveLength(2);

      for (const button of buttons) {
        expect(button.disabled).toBe(false);
      }

      expect(productApi.checkQuantity).toHaveBeenCalledTimes(1);
      expect(element.querySelector('[role="alert"]')).toBeNull();
    });

    it('should block checkout when other cart items exhaust the shared stock', async () => {
      await changeSmallEmbroideryQuantity(2, 3);

      expect(productApi.checkQuantity).toHaveBeenCalledExactlyOnceWith(
        'embroidered-sweatshirt',
        6,
        'test-women-m-black-small',
        0,
      );

      expect(smallInput.value).toBe('1');
      expect(largeInput.value).toBe('3');

      const smallAlert = smallInput.closest('li')?.querySelector('[role="alert"]');
      const largeAlert = largeInput.closest('li')?.querySelector('[role="alert"]');

      expect(smallAlert?.textContent?.trim()).toBe(
        'Pozostałe pozycje w koszyku wykorzystują cały dostępny zapas tego produktu.',
      );

      expect(largeAlert?.textContent?.trim()).toBe(
        'Ze względu na stan magazynowy możesz wybrać maksymalnie 2 szt. w tej pozycji.',
      );

      const buttons = increaseButtons();

      expect(buttons).toHaveLength(2);

      for (const button of buttons) {
        expect(button.disabled).toBe(true);
      }

      expect(element.querySelector('.cart__checkout')).toBeNull();
    });

    it('should translate exhausted shared stock feedback when switching to English', async () => {
      await changeSmallEmbroideryQuantity(2, 3);

      TestBed.inject(TranslocoService).setActiveLang('en');

      await fixture.whenStable();

      const alert = smallInput.closest('li')?.querySelector('[role="alert"]');

      expect(alert?.textContent?.trim()).toBe(
        'Other items in your cart already account for all available stock of this product.',
      );

      expect(productApi.checkQuantity).toHaveBeenCalledTimes(1);
    });

    it('should preserve variant unavailability after a successful check of another embroidery option', async () => {
      productApi.checkQuantity.mockReturnValueOnce(
        throwError(() => new HttpErrorResponse({ status: 404 })),
      );

      smallInput.value = '2';
      smallInput.dispatchEvent(new Event('change'));

      await fixture.whenStable();

      expect(element.querySelector('.cart__checkout')).toBeNull();

      expect(smallInput.closest('li')?.querySelector('[role="alert"]')?.textContent?.trim()).toBe(
        'Produkt jest teraz niedostępny.',
      );

      productApi.checkQuantity.mockReturnValueOnce(of(null));

      largeInput.value = '4';
      largeInput.dispatchEvent(new Event('change'));

      await fixture.whenStable();

      expect(productApi.checkQuantity).toHaveBeenCalledTimes(2);
      expect(largeInput.value).toBe('4');
      expect(smallInput.value).toBe('1');

      expect(smallInput.closest('li')?.querySelector('[role="alert"]')?.textContent?.trim()).toBe(
        'Produkt jest teraz niedostępny.',
      );

      expect(element.querySelector('.cart__checkout')).toBeNull();

      const increase =
        smallInput.parentElement!.querySelector<HTMLButtonElement>('button:last-child')!;

      expect(increase.disabled).toBe(true);
    });

    it('should restore checkout after correcting quantities exceeding shared stock', async () => {
      await changeSmallEmbroideryQuantity(2, 3);

      expect(element.querySelectorAll('[role="alert"]')).toHaveLength(2);
      expect(element.querySelector('.cart__checkout')).toBeNull();

      const decrease =
        largeInput.parentElement!.querySelector<HTMLButtonElement>('button:first-child')!;

      decrease.click();

      await fixture.whenStable();

      expect(smallInput.value).toBe('1');
      expect(largeInput.value).toBe('2');

      expect(element.querySelectorAll('[role="alert"]')).toHaveLength(0);

      const checkout = element.querySelector<HTMLAnchorElement>('.cart__checkout');

      expect(checkout).not.toBeNull();
      expect(checkout?.getAttribute('href')).toBe('/pl/checkout');

      const buttons = increaseButtons();

      expect(buttons).toHaveLength(2);

      for (const button of buttons) {
        expect(button.disabled).toBe(true);
      }

      expect(productApi.checkQuantity).toHaveBeenCalledTimes(1);
    });

    it('should reject excessive quantity and show feedback only for the edited embroidery option', async () => {
      await changeSmallEmbroideryQuantity(3);

      expect(productApi.checkQuantity).toHaveBeenCalledExactlyOnceWith(
        'embroidered-sweatshirt',
        7,
        'test-women-m-black-small',
        0,
      );

      expect(smallInput.value).toBe('1');
      expect(largeInput.value).toBe('3');

      const alerts = element.querySelectorAll('[role="alert"]');

      expect(alerts).toHaveLength(1);
      expect(alerts[0]?.textContent?.trim()).toBe(
        'Ze względu na stan magazynowy możesz wybrać maksymalnie 2 szt. w tej pozycji.',
      );
      expect(smallInput.closest('li')?.querySelector('[role="alert"]')).toBe(alerts[0]);
      expect(largeInput.closest('li')?.querySelector('[role="alert"]')).toBeNull();
    });
  });

  describe('quantity checks across different colors', () => {
    let cart: CartService;
    let element: HTMLElement;
    let input: HTMLInputElement;
    let navyKey: string;

    beforeEach(async () => {
      cart = TestBed.inject(CartService);

      for (const color of ['black', 'navy'] as const) {
        cart.addSweatshirt('embroidered-002', 'pattern-001', {
          fit: 'children',
          size: '92',
          color,
          embroideryOptionId: 'large-back',
        });
      }

      const navyItem = cart.sweatshirts().find((item) => item.configuration.color === 'navy')!;

      navyKey = getCartItemKey(navyItem);
      cart.updateSweatshirtQuantity(navyKey, 3);

      await fixture.whenStable();

      element = fixture.nativeElement as HTMLElement;

      const inputs = element.querySelectorAll<HTMLInputElement>('.cart__quantity-controls input');

      input = Array.from(inputs).find((field) => field.value === '1')!;
    });

    it('should include quantities of other colors when checking the product limit', async () => {
      input.value = '2';
      input.dispatchEvent(new Event('change'));

      await fixture.whenStable();

      expect(productApi.checkQuantity).toHaveBeenCalledExactlyOnceWith(
        'embroidered-sweatshirt',
        3,
        'test-children-92-black-large',
        3,
      );

      expect(
        cart.sweatshirts().find((item) => item.configuration.color === 'black')?.quantity,
      ).toBe(2);
    });

    it('should display the total product limit across all variants when quantity is rejected', async () => {
      productApi.checkQuantity.mockReturnValueOnce(
        of({
          maxQuantity: 2,
          reason: 'PRODUCT_LIMIT' as const,
        }),
      );

      input.value = '3';
      input.dispatchEvent(new Event('change'));

      await fixture.whenStable();

      expect(productApi.checkQuantity).toHaveBeenCalledExactlyOnceWith(
        'embroidered-sweatshirt',
        4,
        'test-children-92-black-large',
        3,
      );

      const alert = element.querySelector('[role="alert"]');

      expect(alert?.textContent).toContain(
        'W jednym zamówieniu możesz kupić maksymalnie 5 szt. tego produktu łącznie, niezależnie od wariantu.',
      );

      expect(input.value).toBe('1');
    });

    it.each([
      {
        reason: 'PRODUCT_LIMIT',
        message: 'Pozostałe warianty tego produktu wyczerpują już limit na jedno zamówienie.',
      },
      {
        reason: 'INSUFFICIENT_STOCK',
        message: 'Produkt jest teraz niedostępny.',
      },
    ] as const)(
      'should display the correct feedback when $reason reduces availability to zero',
      async ({ reason, message }) => {
        productApi.checkQuantity.mockReturnValueOnce(
          of({
            maxQuantity: 0,
            reason,
          }),
        );

        input.value = '2';
        input.dispatchEvent(new Event('change'));

        await fixture.whenStable();

        expect(productApi.checkQuantity).toHaveBeenCalledExactlyOnceWith(
          'embroidered-sweatshirt',
          3,
          'test-children-92-black-large',
          3,
        );

        const alerts = element.querySelectorAll('[role="alert"]');

        expect(alerts).toHaveLength(1);
        expect(alerts[0]?.textContent?.trim()).toBe(message);
        expect(input.value).toBe('1');

        expect(
          cart.sweatshirts().find((item) => item.configuration.color === 'black')?.quantity,
        ).toBe(1);

        const increase =
          input.parentElement!.querySelector<HTMLButtonElement>('button:last-child')!;

        expect(increase.disabled).toBe(true);
      },
    );

    it.each([
      {
        reason: 'PRODUCT_LIMIT',
        maxQuantity: 2,
        message: 'You can order up to 5 units of this product per order across all variants.',
      },
      {
        reason: 'PRODUCT_LIMIT',
        maxQuantity: 0,
        message:
          'Other variants of this product already account for the entire quantity allowed per order.',
      },
      {
        reason: 'INSUFFICIENT_STOCK',
        maxQuantity: 2,
        message: 'Due to limited stock, you can select up to 2 units for this item.',
      },
      {
        reason: 'INSUFFICIENT_STOCK',
        maxQuantity: 0,
        message: 'This product is currently unavailable.',
      },
    ] as const)(
      'should translate $reason feedback with maximum $maxQuantity when switching to English',
      async ({ reason, maxQuantity, message }) => {
        productApi.checkQuantity.mockReturnValueOnce(of({ maxQuantity, reason }));

        input.value = '3';
        input.dispatchEvent(new Event('change'));

        await fixture.whenStable();

        const alert = element.querySelector('[role="alert"]');

        expect(alert).not.toBeNull();

        TestBed.inject(TranslocoService).setActiveLang('en');

        await fixture.whenStable();

        expect(element.querySelector('[role="alert"]')?.textContent?.trim()).toBe(message);

        expect(input.value).toBe('1');
        expect(productApi.checkQuantity).toHaveBeenCalledTimes(1);
      },
    );

    it('should block checkout when the selected variant is no longer available', async () => {
      productApi.checkQuantity.mockReturnValueOnce(
        throwError(() => new HttpErrorResponse({ status: 404 })),
      );

      input.value = '2';
      input.dispatchEvent(new Event('change'));

      await fixture.whenStable();

      const alert = input.closest('li')?.querySelector('[role="alert"]');

      expect(alert?.textContent?.trim()).toBe('Produkt jest teraz niedostępny.');

      expect(input.value).toBe('1');
      expect(element.querySelector('.cart__checkout')).toBeNull();

      const increase = input.parentElement!.querySelector<HTMLButtonElement>('button:last-child')!;

      expect(increase.disabled).toBe(true);
      expect(productApi.checkQuantity).toHaveBeenCalledTimes(1);
    });

    it('should forget variant unavailability after removal and allow adding it again', async () => {
      productApi.checkQuantity.mockReturnValueOnce(
        throwError(() => new HttpErrorResponse({ status: 404 })),
      );

      input.value = '2';
      input.dispatchEvent(new Event('change'));

      await fixture.whenStable();

      expect(element.querySelector('.cart__checkout')).toBeNull();

      const remove = input.closest('li')!.querySelector<HTMLButtonElement>('.cart__remove')!;

      remove.click();

      await fixture.whenStable();

      expect(cart.sweatshirts()).toHaveLength(1);
      expect(cart.sweatshirts()[0]?.configuration.color).toBe('navy');
      expect(element.querySelector('[role="alert"]')).toBeNull();
      expect(element.querySelector('.cart__checkout')).not.toBeNull();

      expect(
        cart.addSweatshirt('embroidered-002', 'pattern-001', {
          fit: 'children',
          size: '92',
          color: 'black',
          embroideryOptionId: 'large-back',
        }),
      ).toBe(true);

      await fixture.whenStable();

      expect(cart.sweatshirts()).toHaveLength(2);
      expect(element.querySelector('[role="alert"]')).toBeNull();
      expect(element.querySelector('.cart__checkout')).not.toBeNull();

      const inputs = element.querySelectorAll<HTMLInputElement>('.cart__quantity-controls input');

      const restoredInput = Array.from(inputs).find((field) => field.value === '1')!;

      const increase =
        restoredInput.parentElement!.querySelector<HTMLButtonElement>('button:last-child')!;

      expect(increase.disabled).toBe(false);
    });

    it('should release pending quantity checks after timeout and allow retry', () => {
      vi.useFakeTimers({
        toFake: ['setInterval', 'clearInterval'],
      });

      try {
        productApi.checkQuantity.mockReturnValueOnce(NEVER);

        input.value = '2';
        input.dispatchEvent(new Event('change'));
        fixture.detectChanges();

        const increase =
          input.parentElement!.querySelector<HTMLButtonElement>('button:last-child')!;

        expect(increase.disabled).toBe(true);
        expect(input.disabled).toBe(true);
        expect(element.querySelector('.cart__checkout')).toBeNull();

        vi.advanceTimersByTime(9_999);
        fixture.detectChanges();

        expect(increase.disabled).toBe(true);
        expect(element.querySelector('[role="alert"]')).toBeNull();

        vi.advanceTimersByTime(1);
        fixture.detectChanges();

        expect(element.querySelector('[role="alert"]')?.textContent?.trim()).toBe(
          'Nie udało się sprawdzić dostępności. Spróbuj ponownie.',
        );

        expect(input.value).toBe('1');
        expect(input.disabled).toBe(false);
        expect(increase.disabled).toBe(false);
        expect(element.querySelector('.cart__checkout')).not.toBeNull();

        productApi.checkQuantity.mockReturnValueOnce(of(null));

        increase.click();
        fixture.detectChanges();

        expect(productApi.checkQuantity).toHaveBeenCalledTimes(2);
        expect(input.value).toBe('2');
        expect(element.querySelector('[role="alert"]')).toBeNull();
      } finally {
        vi.useRealTimers();
      }
    });

    it.each([0, 500, 503])(
      'should preserve cart quantities and allow retry after availability check fails with status %i',
      async (status) => {
        productApi.checkQuantity.mockReturnValueOnce(
          throwError(() => new HttpErrorResponse({ status })),
        );

        input.value = '2';
        input.dispatchEvent(new Event('change'));

        await fixture.whenStable();

        const alert = input.closest('li')?.querySelector('[role="alert"]');

        expect(alert?.textContent?.trim()).toBe(
          'Nie udało się sprawdzić dostępności. Spróbuj ponownie.',
        );

        expect(input.value).toBe('1');

        expect(
          cart.sweatshirts().find((item) => item.configuration.color === 'black')?.quantity,
        ).toBe(1);

        expect(
          cart.sweatshirts().find((item) => item.configuration.color === 'navy')?.quantity,
        ).toBe(3);

        const increase =
          input.parentElement!.querySelector<HTMLButtonElement>('button:last-child')!;

        expect(increase.disabled).toBe(false);

        productApi.checkQuantity.mockReturnValueOnce(of(null));

        increase.click();

        await fixture.whenStable();

        expect(productApi.checkQuantity).toHaveBeenCalledTimes(2);
        expect(element.querySelector('[role="alert"]')).toBeNull();
        expect(input.value).toBe('2');

        expect(
          cart.sweatshirts().find((item) => item.configuration.color === 'black')?.quantity,
        ).toBe(2);

        expect(element.querySelector('.cart__checkout')).not.toBeNull();
      },
    );

    it('should allow increasing quantity again after another color releases product capacity', async () => {
      productApi.checkQuantity.mockReturnValueOnce(
        of({
          maxQuantity: 2,
          reason: 'PRODUCT_LIMIT' as const,
        }),
      );

      input.value = '2';
      input.dispatchEvent(new Event('change'));

      await fixture.whenStable();

      const increase = input.parentElement!.querySelectorAll<HTMLButtonElement>('button')[1]!;

      expect(increase.disabled).toBe(true);
      expect(element.querySelector('[role="alert"]')).toBeNull();

      cart.updateSweatshirtQuantity(navyKey, 2);

      await fixture.whenStable();

      expect(increase.disabled).toBe(false);
    });

    it('should preserve the stock limit after another color quantity decreases', async () => {
      productApi.checkQuantity.mockReturnValueOnce(
        of({
          maxQuantity: 2,
          reason: 'INSUFFICIENT_STOCK' as const,
        }),
      );

      input.value = '2';
      input.dispatchEvent(new Event('change'));

      await fixture.whenStable();

      const increase = input.parentElement!.querySelectorAll<HTMLButtonElement>('button')[1]!;

      expect(increase.disabled).toBe(true);
      expect(element.querySelector('[role="alert"]')).toBeNull();

      cart.updateSweatshirtQuantity(navyKey, 2);

      await fixture.whenStable();

      expect(increase.disabled).toBe(true);
      expect(productApi.checkQuantity).toHaveBeenCalledTimes(1);

      expect(
        cart.sweatshirts().find((item) => item.configuration.color === 'black')?.quantity,
      ).toBe(2);
    });

    it.each(['success', 'error'] as const)(
      'should ignore a stale quantity check %s after another color quantity changes',
      async (outcome) => {
        const response = new Subject<QuantityLimit | null>();

        productApi.checkQuantity.mockReturnValueOnce(response.asObservable());

        input.value = '2';
        input.dispatchEvent(new Event('change'));

        expect(productApi.checkQuantity).toHaveBeenCalledExactlyOnceWith(
          'embroidered-sweatshirt',
          3,
          'test-children-92-black-large',
          3,
        );

        cart.updateSweatshirtQuantity(navyKey, 4);

        if (outcome === 'success') {
          response.next(null);
          response.complete();
        } else {
          response.error(new Error('Quantity check failed'));
        }

        await fixture.whenStable();

        expect(
          cart.sweatshirts().find((item) => item.configuration.color === 'black')?.quantity,
        ).toBe(1);

        expect(
          cart.sweatshirts().find((item) => item.configuration.color === 'navy')?.quantity,
        ).toBe(4);

        expect(element.querySelector('[role="alert"]')).toBeNull();
      },
    );
  });

  describe('quantity checks across physical product options', () => {
    let cart: CartService;
    let element: HTMLElement;

    const keyring: EmbroideredProduct = {
      id: 'physical-test-keyring',
      slug: 'physical-test-keyring',
      category: 'embroidered-products',
      productType: 'physical',
      name: {
        pl: 'Brelok testowy',
        en: 'Test keyring',
      },
      description: {
        pl: 'Brelok w dwóch kolorach.',
        en: 'Keyring available in two colors.',
      },
      priceInGrosz: 2900,
      priceType: 'fixed',
      madeToOrder: false,
      personalizationAvailable: false,
      variantAttributes: [{ name: 'Color', values: ['Green', 'Black'] }],
    };

    beforeEach(async () => {
      const catalog = TestBed.inject(ProductCatalogService) as unknown as ReturnType<
        typeof createProductCatalogMock
      >;

      catalog.state.set({
        status: 'ready',
        products: [...catalog.products(), keyring],
      });

      cart = TestBed.inject(CartService);

      expect(cart.addPhysical(keyring, { Color: 'Green' })).toBe(true);
      expect(cart.addPhysical(keyring, { Color: 'Black' })).toBe(true);

      await fixture.whenStable();

      element = fixture.nativeElement as HTMLElement;
    });

    it('should isolate a failed stock check to the edited physical product option and allow retry', async () => {
      productApi.checkQuantity.mockReturnValueOnce(
        throwError(() => new HttpErrorResponse({ status: 503 })),
      );

      const lines = Array.from(element.querySelectorAll<HTMLElement>('.cart__item'));

      const blackLine = lines.find((line) => line.textContent?.includes('Black'))!;

      const greenLine = lines.find((line) => line.textContent?.includes('Green'))!;

      const input = blackLine.querySelector<HTMLInputElement>('.cart__quantity-controls input')!;

      input.value = '2';
      input.dispatchEvent(new Event('change'));

      await fixture.whenStable();

      expect(blackLine.querySelector('[role="alert"]')?.textContent?.trim()).toBe(
        'Nie udało się sprawdzić dostępności. Spróbuj ponownie.',
      );

      expect(greenLine.querySelector('[role="alert"]')).toBeNull();
      expect(element.querySelectorAll('[role="alert"]')).toHaveLength(1);
      expect(input.value).toBe('1');

      expect(cart.physicalItems().map((item) => item.quantity)).toEqual([1, 1]);

      const increase = blackLine.querySelector<HTMLButtonElement>(
        '.cart__quantity-controls button:last-child',
      )!;

      expect(increase.disabled).toBe(false);

      productApi.checkQuantity.mockReturnValueOnce(of(null));

      increase.click();
      await fixture.whenStable();

      expect(productApi.checkQuantity).toHaveBeenCalledTimes(2);
      expect(element.querySelector('[role="alert"]')).toBeNull();
      expect(input.value).toBe('2');

      expect(cart.physicalItems().find((item) => item.options['Color'] === 'Black')?.quantity).toBe(
        2,
      );

      expect(cart.physicalItems().find((item) => item.options['Color'] === 'Green')?.quantity).toBe(
        1,
      );

      expect(element.querySelector('.cart__checkout')).not.toBeNull();
    });

    it.each(['INSUFFICIENT_STOCK', 'PRODUCT_LIMIT'] as const)(
      'should display %s feedback only for the edited physical product option',
      async (reason) => {
        productApi.checkQuantity.mockReturnValueOnce(of({ maxQuantity: 2, reason }));

        const lines = Array.from(element.querySelectorAll<HTMLElement>('.cart__item'));

        const blackLine = lines.find((line) => line.textContent?.includes('Black'))!;

        const greenLine = lines.find((line) => line.textContent?.includes('Green'))!;

        const input = blackLine.querySelector<HTMLInputElement>('.cart__quantity-controls input')!;

        input.value = '2';
        input.dispatchEvent(new Event('change'));

        await fixture.whenStable();

        expect(productApi.checkQuantity).toHaveBeenCalledExactlyOnceWith(
          keyring.slug,
          4,
          undefined,
          0,
        );

        expect(cart.physicalItems()).toHaveLength(2);
        expect(input.value).toBe('1');

        expect(blackLine.querySelector('[role="alert"]')).not.toBeNull();
        expect(greenLine.querySelector('[role="alert"]')).toBeNull();

        expect(element.querySelectorAll('[role="alert"]')).toHaveLength(1);

        const buttons = element.querySelectorAll<HTMLButtonElement>(
          '.cart__quantity-controls button:last-child',
        );

        expect(buttons).toHaveLength(2);

        for (const button of buttons) {
          expect(button.disabled).toBe(true);
        }

        expect(element.querySelector('.cart__checkout')).not.toBeNull();
      },
    );
  });

  it('should disable increasing quantity at the limit', async () => {
    const cart = TestBed.inject(CartService);

    cart.addSweatshirt('embroidered-002', 'pattern-001', {
      fit: 'women',
      size: 'M',
      color: 'black',
      embroideryOptionId: 'small-front',
    });

    const key = getCartItemKey(cart.sweatshirts()[0]!);

    cart.updateSweatshirtQuantity(key, MAX_CART_ITEM_QUANTITY);
    await fixture.whenStable();

    const element = fixture.nativeElement as HTMLElement;
    const buttons = element.querySelectorAll<HTMLButtonElement>('.cart__quantity-controls button');

    expect(buttons).toHaveLength(2);
    expect(buttons[0]!.disabled).toBe(false);
    expect(buttons[1]!.disabled).toBe(true);

    buttons[0]!.click();
    await fixture.whenStable();

    expect(cart.sweatshirts()[0]?.quantity).toBe(MAX_CART_ITEM_QUANTITY - 1);
    expect(buttons[1]!.disabled).toBe(false);
  });
});
