import { HttpErrorResponse } from '@angular/common/http';
import { finalize, timeout } from 'rxjs';
import { ProductImage } from '../../shared/components/product-image/product-image';
import type { ProductImage as ImageModel } from '../products/product.model';
import { Component, computed, DestroyRef, inject, linkedSignal, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ProductApiService } from '../products/product-api.service';
import type { QuantityLimitReason } from '../products/quantity-limit.model';
import { RouterLink } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { CartService } from './cart.service';
import { MAX_CART_ITEM_QUANTITY } from './cart-item.model';
import type { CartItem } from './cart-item.model';
import { getGarmentCartQuantities, hasSameGarmentStock } from './cart-product-quantities';
import type { CartProductQuantities } from './cart-product-quantities';
import { getProductLimitFeedback } from '../products/product-limit-feedback';

type ShippableItem = Exclude<CartItem, { kind: 'digital' }>;

interface CartQuantityLimit {
  readonly max: number | null;
  readonly reason: QuantityLimitReason | null;
  readonly rejectedLineKey: string | null;
  readonly otherStockQuantity: number;
}

@Component({
  selector: 'app-cart',
  imports: [RouterLink, TranslocoPipe, ProductImage],
  templateUrl: './cart.html',
  styleUrl: './cart.scss',
})
export class Cart {
  private readonly transloco = inject(TranslocoService);
  private readonly productApi = inject(ProductApiService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly recordedLimits = signal(new Map<string, CartQuantityLimit>());

  private readonly stockLimits = computed(() => {
    const limits = new Map<string, CartQuantityLimit>();

    for (const [key, limit] of this.recordedLimits()) {
      if (limit.reason === 'PRODUCT_LIMIT') {
        const { productQuantity, stockQuantity } = this.cartQuantities(key);

        if (productQuantity - stockQuantity !== limit.otherStockQuantity) {
          continue;
        }
      }

      limits.set(key, limit);
    }

    return limits;
  });
  private readonly pendingChecks = signal(new Set<string>());

  protected readonly maxItemQuantity = MAX_CART_ITEM_QUANTITY;

  private readonly activeLanguage = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  protected readonly language = computed<'pl' | 'en'>(() =>
    this.activeLanguage() === 'en' ? 'en' : 'pl',
  );

  protected readonly cart = inject(CartService);

  private readonly unavailableIds = linkedSignal<ReadonlySet<string>, ReadonlySet<string>>({
    source: () => {
      const ids = new Set<string>();

      for (const line of this.cart.sweatshirtLines()) {
        if (line.variantId) {
          ids.add(line.variantId);
        }
      }

      for (const item of this.cart.physicalItems()) {
        ids.add(item.productId);
      }

      return ids;
    },
    computation: (activeIds, previous) => {
      if (!previous) {
        return new Set<string>();
      }

      return new Set([...previous.value].filter((id) => activeIds.has(id)));
    },
  });

  protected readonly priceFormatter = computed(
    () =>
      new Intl.NumberFormat(this.language(), {
        style: 'currency',
        currency: 'PLN',
      }),
  );

  protected readonly sweatshirtLines = this.cart.sweatshirtLines;
  protected readonly canCheckout = computed(
    () =>
      this.cart.pricingStatus() === 'ready' &&
      this.pendingChecks().size === 0 &&
      this.unavailableIds().size === 0 &&
      ![...this.stockLimits()].some(
        ([productId, limit]) => limit.max !== null && this.productQuantity(productId) > limit.max,
      ),
  );

  protected changeQuantity(
    key: string,
    item: ShippableItem,
    slug: string | undefined,
    quantity: number,
    variantId?: string,
  ): void {
    if (!Number.isInteger(quantity) || quantity < 1 || quantity > this.maxItemQuantity) return;

    const productId = variantId ?? item.productId;
    if (item.kind === 'sweatshirt' && !variantId && quantity > item.quantity) return;
    if (quantity <= item.quantity) {
      this.updateQuantity(key, item, quantity);
      const limit = this.stockLimits().get(productId);
      if (limit) {
        this.setStockLimit(productId, {
          ...limit,
          rejectedLineKey: null,
        });
      }
      return;
    }
    if (!slug || this.isCheckingQuantity(productId)) return;

    const { productQuantity, stockQuantity } = this.cartQuantities(productId);
    const otherStockQuantity = productQuantity - stockQuantity;
    const requested = stockQuantity - item.quantity + quantity;

    const quantitiesChanged = (): boolean => {
      const current = this.cartQuantities(productId);

      return current.productQuantity !== productQuantity || current.stockQuantity !== stockQuantity;
    };
    this.pendingChecks.update((pending) => new Set(pending).add(productId));

    // Checking one additional unit detects the point where the + button should stop.
    this.productApi
      .checkQuantity(slug, requested + 1, variantId, otherStockQuantity)
      .pipe(
        timeout(10_000),
        takeUntilDestroyed(this.destroyRef),
        finalize(() =>
          this.pendingChecks.update(
            (pending) => new Set([...pending].filter((id) => id !== productId)),
          ),
        ),
      )
      .subscribe({
        next: (result) => {
          if (quantitiesChanged()) return;

          this.setUnavailable(productId, false);

          const max = result?.maxQuantity ?? null;
          const rejected = max !== null && requested > max;
          this.setStockLimit(productId, {
            max,
            reason: result?.reason ?? null,
            rejectedLineKey: rejected ? key : null,
            otherStockQuantity,
          });
          if (!rejected) this.updateQuantity(key, item, quantity);
        },
        error: (error: unknown) => {
          if (quantitiesChanged()) return;

          if (error instanceof HttpErrorResponse && error.status === 404) {
            this.setUnavailable(productId, true);
            return;
          }

          this.setStockLimit(productId, {
            max: null,
            reason: null,
            rejectedLineKey: key,
            otherStockQuantity,
          });
        },
      });
  }

  protected changeTypedQuantity(
    key: string,
    item: ShippableItem,
    slug: string | undefined,
    input: HTMLInputElement,
    variantId?: string,
  ): void {
    const quantity = input.validity.valid ? input.valueAsNumber : item.quantity;
    input.value = String(item.quantity);
    this.changeQuantity(key, item, slug, quantity, variantId);
  }

  protected isCheckingQuantity(productId: string): boolean {
    return this.pendingChecks().has(productId);
  }

  protected canIncreaseQuantity(item: ShippableItem, variantId?: string): boolean {
    if (item.kind === 'sweatshirt' && !variantId) return false;

    const key = variantId ?? item.productId;
    const max = this.stockLimits().get(key)?.max;

    return (
      item.quantity < this.maxItemQuantity &&
      !this.unavailableIds().has(key) &&
      !this.isCheckingQuantity(key) &&
      (max == null || this.productQuantity(key) < max)
    );
  }

  protected quantityFeedback(
    productId: string,
    lineKey: string,
    itemQuantity: number,
  ): { key: string; max: number | null } | null {
    const stockQuantity = this.productQuantity(productId);

    if (stockQuantity === 0) {
      return null;
    }

    if (this.unavailableIds().has(productId)) {
      return { key: 'cart.stockUnavailable', max: 0 };
    }

    const limit = this.stockLimits().get(productId);

    if (!limit) {
      return null;
    }

    const rejectedLine = limit.rejectedLineKey === lineKey;
    const exceedsLimit = limit.max !== null && stockQuantity > limit.max;

    if (!rejectedLine && !exceedsLimit) {
      return null;
    }

    if (limit.max === null) {
      return { key: 'cart.stockCheckFailed', max: null };
    }

    if (limit.reason === 'PRODUCT_LIMIT') {
      return getProductLimitFeedback(limit.max, limit.otherStockQuantity);
    }

    return this.stockFeedback(limit.max, stockQuantity, itemQuantity);
  }

  private stockFeedback(
    max: number,
    stockQuantity: number,
    itemQuantity: number,
  ): { key: string; max: number | null } {
    if (max === 0) {
      return { key: 'cart.stockUnavailable', max: 0 };
    }

    const otherItemsQuantity = stockQuantity - itemQuantity;
    const availableQuantity = Math.max(0, max - otherItemsQuantity);

    if (availableQuantity === 0) {
      return { key: 'cart.itemStockExhausted', max: null };
    }

    return {
      key: 'cart.itemStockLimit',
      max: availableQuantity,
    };
  }

  private sharedStockVariantIds(variantId: string): string[] {
    const lines = this.sweatshirtLines();
    const garment = lines.find((line) => line.variantId === variantId)?.item;

    if (!garment) {
      return [variantId];
    }

    return lines
      .filter(
        (line) =>
          line.item.productId === garment.productId &&
          hasSameGarmentStock(line.item.configuration, garment.configuration),
      )
      .map((line) => line.variantId)
      .filter((id): id is string => id != null);
  }

  private setUnavailable(productId: string, unavailable: boolean): void {
    this.unavailableIds.update((ids) => {
      if (ids.has(productId) === unavailable) {
        return ids;
      }

      const updated = new Set(ids);

      if (unavailable) {
        updated.add(productId);
      } else {
        updated.delete(productId);
      }

      return updated;
    });
  }

  private setStockLimit(productId: string, limit: CartQuantityLimit): void {
    const keys =
      limit.reason === null && limit.rejectedLineKey !== null
        ? [productId]
        : this.sharedStockVariantIds(productId);

    this.recordedLimits.update((limits) => {
      const updated = new Map(limits);

      for (const key of keys) {
        updated.set(key, limit);
      }

      return updated;
    });
  }

  private updateQuantity(key: string, item: ShippableItem, quantity: number): void {
    if (item.kind === 'sweatshirt') {
      this.cart.updateSweatshirtQuantity(key, quantity);
    } else {
      this.cart.updatePhysicalQuantity(key, quantity);
    }
  }

  private cartQuantities(productId: string): CartProductQuantities {
    const garment = this.cart.sweatshirtLines().find((line) => line.variantId === productId)?.item;

    if (garment) {
      return getGarmentCartQuantities(
        this.cart.sweatshirts(),
        garment.productId,
        garment.configuration,
      );
    }

    const quantity = this.cart
      .physicalItems()
      .reduce((total, item) => (item.productId === productId ? total + item.quantity : total), 0);

    return {
      productQuantity: quantity,
      stockQuantity: quantity,
    };
  }

  private productQuantity(productId: string): number {
    return this.cartQuantities(productId).stockQuantity;
  }

  protected primaryImage(images: readonly ImageModel[] | undefined): ImageModel | null {
    return images?.find((image) => image.primaryImage) ?? images?.[0] ?? null;
  }

  protected formatPrice(priceInGrosz: number | null): string {
    return priceInGrosz === null ? '—' : this.priceFormatter().format(priceInGrosz / 100);
  }
}
