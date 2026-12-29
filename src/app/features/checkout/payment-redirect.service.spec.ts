import { DOCUMENT } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { PaymentRedirectService } from './payment-redirect.service';

describe('PaymentRedirectService', () => {
  let service: PaymentRedirectService;

  const assign = vi.fn();

  const mockDocument = {
    defaultView: {
      location: { assign },
    },
  };

  beforeEach(() => {
    assign.mockReset();

    TestBed.configureTestingModule({
      providers: [{ provide: DOCUMENT, useValue: mockDocument }],
    });

    service = TestBed.inject(PaymentRedirectService);
  });

  it('should redirect to a valid Stripe Checkout URL', () => {
    const url = 'https://checkout.stripe.com/c/pay/test';

    service.redirect(url);

    expect(assign).toHaveBeenCalledExactlyOnceWith(url);
  });

  it('should preserve query parameters during redirection', () => {
    const url = 'https://checkout.stripe.com/c/pay/test?locale=pl';

    service.redirect(url);

    expect(assign).toHaveBeenCalledExactlyOnceWith(url);
  });

  it('should accept the default HTTPS port', () => {
    service.redirect('https://checkout.stripe.com:443/c/pay/test');

    expect(assign).toHaveBeenCalledExactlyOnceWith('https://checkout.stripe.com/c/pay/test');
  });

  it.each([
    'http://checkout.stripe.com/c/pay/test',
    'https://example.com/c/pay/test',
    'https://stripe.com/c/pay/test',
    'https://checkout.stripe.com.example.com/c/pay/test',
    'https://checkout.stripe.com:8080/c/pay/test',
    'https://user@checkout.stripe.com/c/pay/test',
    'https://user:password@checkout.stripe.com/c/pay/test',
  ])('should reject an untrusted checkout URL: %s', (url) => {
    expect(() => service.redirect(url)).toThrow('Invalid Stripe Checkout URL');

    expect(assign).not.toHaveBeenCalled();
  });

  it.each(['', 'invalid-url', '/relative/path'])('should reject a malformed URL: %s', (url) => {
    expect(() => service.redirect(url)).toThrow();

    expect(assign).not.toHaveBeenCalled();
  });

    it('should reject redirection when browser navigation is unavailable', () => {
      const document = TestBed.inject(DOCUMENT);

      Object.defineProperty(document, 'defaultView', {
        configurable: true,
        value: null,
      });

      expect(() => service.redirect('https://checkout.stripe.com/c/pay/test')).toThrow(
        'Browser navigation is unavailable',
      );

      expect(assign).not.toHaveBeenCalled();

      Object.defineProperty(document, 'defaultView', {
        configurable: true,
        value: { location: { assign } },
      });
    });
});
