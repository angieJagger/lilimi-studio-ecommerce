import { describe, expect, it } from 'vitest';
import {
  applyCspNonce,
  createHtmlSecurityHeaders,
  secureHtmlResponse,
} from './html-security-response';

describe('createHtmlSecurityHeaders', () => {
  const policy = "default-src 'self'; script-src 'self' 'nonce-test'";

  it('should enforce the content security policy', () => {
    const headers = createHtmlSecurityHeaders(new Headers(), policy);

    expect(headers.get('Content-Security-Policy')).toBe(policy);
  });

  it('should prevent caching of HTML responses containing a nonce', () => {
    const original = new Headers({
      'Cache-Control': 'public, max-age=3600',
    });

    const headers = createHtmlSecurityHeaders(original, policy);

    expect(headers.get('Cache-Control')).toBe('no-store');
  });

  it.each(['Content-Length', 'ETag', 'Last-Modified'])(
    'should remove the obsolete %s header',
    (name) => {
      const original = new Headers({ [name]: '123' });

      const headers = createHtmlSecurityHeaders(original, policy);

      expect(headers.has(name)).toBe(false);
    },
  );

  it('should preserve unrelated response headers', () => {
    const original = new Headers({
      'Content-Type': 'text/html; charset=utf-8',
      'X-Robots-Tag': 'noindex',
      'Retry-After': '120',
    });

    const headers = createHtmlSecurityHeaders(original, policy);

    expect(headers.get('Content-Type')).toBe('text/html; charset=utf-8');
    expect(headers.get('X-Robots-Tag')).toBe('noindex');
    expect(headers.get('Retry-After')).toBe('120');
  });

  it('should leave the original headers unchanged', () => {
    const original = new Headers({
      'Cache-Control': 'no-cache',
      'Content-Length': '1024',
    });

    createHtmlSecurityHeaders(original, policy);

    expect(original.get('Cache-Control')).toBe('no-cache');
    expect(original.get('Content-Length')).toBe('1024');
    expect(original.has('Content-Security-Policy')).toBe(false);
  });
});

describe('applyCspNonce', () => {
  const nonce = 'testNonceValue123456789';

  it.each([
    '<script nonce="__CSP_NONCE__"></script>',
    '<style nonce="__CSP_NONCE__"></style>',
    '<link rel="stylesheet" nonce="__CSP_NONCE__">',
    '<app-root ngCspNonce="__CSP_NONCE__"></app-root>',
  ])('should replace the nonce placeholder in %s', (element) => {
    const html = `<html><body>${element}</body></html>`;

    expect(applyCspNonce(html, nonce)).toBe(html.replace('__CSP_NONCE__', nonce));
  });

  it('should replace multiple nonce attributes in the same document', () => {
    const html = `
      <html>
        <head>
          <style nonce="__CSP_NONCE__"></style>
        </head>
        <body>
          <app-root ngcspnonce="__CSP_NONCE__"></app-root>
          <script nonce="__CSP_NONCE__"></script>
        </body>
      </html>
    `;

    const result = applyCspNonce(html, nonce);

    expect(result).not.toContain('__CSP_NONCE__');
    expect(result.split(nonce)).toHaveLength(4);
  });

  it('should replace the nonce on the stylesheet fallback inside head noscript', () => {
    const html = `
    <html>
      <head>
        <noscript>
          <link rel="stylesheet" href="styles.css" nonce="__CSP_NONCE__">
        </noscript>
      </head>
      <body></body>
    </html>
  `;

    expect(applyCspNonce(html, nonce)).toBe(html.replace('__CSP_NONCE__', nonce));
  });

  it('should preserve nonce placeholders inside body noscript', () => {
    const html = `
    <html>
      <body>
        <noscript>
          <link rel="stylesheet" href="styles.css" nonce="__CSP_NONCE__">
        </noscript>
      </body>
    </html>
  `;

    expect(applyCspNonce(html, nonce)).toBe(html);
  });

  it('should preserve application content and unrelated attributes', () => {
    const html = `
      <html>
        <body>
          <app-root>
            <p>Product description __CSP_NONCE__</p>
            <span data-value="__CSP_NONCE__"></span>
          </app-root>
          <!-- __CSP_NONCE__ -->
          <script type="application/json">
            {"name":"__CSP_NONCE__"}
          </script>
        </body>
      </html>
    `;

    expect(applyCspNonce(html, nonce)).toBe(html);
  });

  it('should preserve scripts without a placeholder', () => {
    const html = `
      <html>
        <body>
          <script src="main.js"></script>
          <script nonce="existing-nonce"></script>
        </body>
      </html>
    `;

    expect(applyCspNonce(html, nonce)).toBe(html);
  });
});

describe('secureHtmlResponse', () => {
  const html = '<html><body><app-root ngcspnonce="__CSP_NONCE__"></app-root></body></html>';

  function createHtmlResponse(status = 200): Response {
    return new Response(html, {
      status,
      headers: {
        'Content-Type': 'text/html; charset=utf-8',
      },
    });
  }

  it('should use the same nonce in the HTML and CSP header', async () => {
    const response = await secureHtmlResponse(createHtmlResponse());
    const body = await response.text();
    const policy = response.headers.get('Content-Security-Policy');

    const nonce = body.match(/ngcspnonce="([^"]+)"/)?.[1];

    expect(nonce).toBeDefined();
    expect(body).not.toContain('__CSP_NONCE__');
    expect(policy).toContain(`'nonce-${nonce}'`);
    expect(response.headers.get('Cache-Control')).toBe('no-store');
  });

  it('should generate a unique nonce for each HTML response', async () => {
    const first = await secureHtmlResponse(createHtmlResponse());
    const second = await secureHtmlResponse(createHtmlResponse());

    expect(await first.text()).not.toBe(await second.text());
  });

  it.each([403, 404, 500, 503])('should preserve HTTP status %i', async (status) => {
    const response = await secureHtmlResponse(createHtmlResponse(status));

    expect(response.status).toBe(status);
  });

  it('should leave JSON responses unchanged', async () => {
    const original = Response.json({ success: true });

    expect(await secureHtmlResponse(original)).toBe(original);
    expect(original.bodyUsed).toBe(false);
  });

  it('should leave redirects unchanged', async () => {
    const original = Response.redirect('https://example.com', 302);

    expect(await secureHtmlResponse(original)).toBe(original);
  });

  it('should leave responses without a body unchanged', async () => {
    const original = new Response(null, {
      status: 204,
      headers: { 'Content-Type': 'text/html' },
    });

    expect(await secureHtmlResponse(original)).toBe(original);
  });

  it('should leave partial responses unchanged', async () => {
    const original = createHtmlResponse(206);

    expect(await secureHtmlResponse(original)).toBe(original);
  });
});
