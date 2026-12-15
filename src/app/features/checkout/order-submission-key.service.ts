import { Injectable } from '@angular/core';
import type { CreateOrderRequest } from './order.model';

type HashVersion = 1 | 2;

interface PendingSubmission {
  readonly key: string;
  readonly signature: string;
  readonly hashVersion: HashVersion;
  readonly completed: boolean;
}

@Injectable({
  providedIn: 'root',
})
export class OrderSubmissionKeyService {
  private static readonly LEGACY_HASH_VERSION = 1;
  private static readonly CURRENT_HASH_VERSION = 2;

  private readonly storageKey = 'lilimi.pending-order-submission';
  private pending: PendingSubmission | null = null;

  async getKey(request: CreateOrderRequest): Promise<string> {
    const signature = await this.hash(request, OrderSubmissionKeyService.CURRENT_HASH_VERSION);

    let existing = this.pending ?? this.readStored();

    let legacySignature: string | undefined;

    if (
      existing &&
      !existing.completed &&
      existing.hashVersion === OrderSubmissionKeyService.LEGACY_HASH_VERSION
    ) {
      legacySignature = await this.hash(request, OrderSubmissionKeyService.LEGACY_HASH_VERSION);

      existing = this.pending ?? this.readStored();
    }

    if (existing && !existing.completed) {
      const expectedSignature =
        existing.hashVersion === OrderSubmissionKeyService.CURRENT_HASH_VERSION
          ? signature
          : legacySignature;

      if (existing.signature === expectedSignature) {
        this.pending = existing;
        return existing.key;
      }
    }

    this.pending = {
      key: crypto.randomUUID(),
      signature,
      hashVersion: OrderSubmissionKeyService.CURRENT_HASH_VERSION,
      completed: false,
    };

    this.writeStored(this.pending);

    return this.pending.key;
  }

  markCompleted(key: string): void {
    if (this.pending?.key !== key) {
      return;
    }

    this.pending = {
      ...this.pending,
      completed: true,
    };

    this.writeStored(this.pending);
  }

  private normalizeRequest(request: CreateOrderRequest): CreateOrderRequest {
    return {
      ...request,
      items: request.items.map((item) => {
        if (item.kind !== 'physical') {
          return item;
        }

        return {
          ...item,
          options: Object.fromEntries(
            Object.keys(item.options)
              .sort()
              .map((key) => [key, item.options[key]]),
          ),
        };
      }),
    };
  }

  private async hash(request: CreateOrderRequest, hashVersion: HashVersion): Promise<string> {
    const payload =
      hashVersion === OrderSubmissionKeyService.LEGACY_HASH_VERSION
        ? request
        : this.normalizeRequest(request);

    const bytes = new TextEncoder().encode(JSON.stringify(payload));
    const digest = await crypto.subtle.digest('SHA-256', bytes);

    return Array.from(new Uint8Array(digest))
      .map((value) => value.toString(16).padStart(2, '0'))
      .join('');
  }

  private readStored(): PendingSubmission | null {
    try {
      const stored = sessionStorage.getItem(this.storageKey);

      if (!stored) {
        return null;
      }

      const value = JSON.parse(stored);

      const hashVersion =
        value?.hashVersion === undefined
          ? OrderSubmissionKeyService.LEGACY_HASH_VERSION
          : value.hashVersion;

      if (
        typeof value?.key !== 'string' ||
        typeof value?.signature !== 'string' ||
        !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value.key) ||
        !/^[0-9a-f]{64}$/.test(value.signature) ||
        (hashVersion !== OrderSubmissionKeyService.LEGACY_HASH_VERSION &&
          hashVersion !== OrderSubmissionKeyService.CURRENT_HASH_VERSION)
      ) {
        return null;
      }

      return {
        key: value.key,
        signature: value.signature,
        hashVersion,
        completed: value.completed === true,
      };
    } catch {
      return null;
    }
  }

  private writeStored(value: PendingSubmission): void {
    try {
      sessionStorage.setItem(this.storageKey, JSON.stringify(value));
    } catch {
      // The in-memory key still supports retries in this page.
    }
  }
}
