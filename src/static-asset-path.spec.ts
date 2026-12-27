import { describe, expect, it } from 'vitest';
import { isHtmlFilePath, isStaticAssetPath } from './static-asset-path';

describe('isStaticAssetPath', () => {
  it.each([
    '/images/missing.png',
    '/favicon.ico',
    '/chunk-ZNHbafBV.js',
    '/robots.txt',
    '/wp-login.php',
    '/.well-known/security.txt',
  ])('should treat a file request as a static asset: %s', (path) => {
    expect(isStaticAssetPath(path)).toBe(true);
  });

  it.each([
    '/',
    '/pl',
    '/pl/products/lilimi-hoodie',
    '/en/services/web-design',
    '/pl/nie-ma-takiej-strony',
  ])('should treat a page request as a page: %s', (path) => {
    expect(isStaticAssetPath(path)).toBe(false);
  });
});

describe('isHtmlFilePath', () => {
  it.each([
    '/index.html',
    '/index.csr.html',
    '/pl/services/index.html',
    '/errors/500.html',
    '/page.htm',
    '/INDEX.HTML',
    '/page.HtMl',
    '/index%2Ehtml',
    '/index.%68tml',
  ])('should recognize an HTML file request: %s', (path) => {
    expect(isHtmlFilePath(path)).toBe(true);
  });

  it.each([
    '/',
    '/pl',
    '/pl/services',
    '/api/products',
    '/images/logo.webp',
    '/styles.css',
    '/main.js',
    '/index.html.js',
    '/html/example',
  ])('should preserve non-HTML paths: %s', (path) => {
    expect(isHtmlFilePath(path)).toBe(false);
  });

  it.each(['/invalid%', '/invalid%ZZ', '/invalid%E0%A4%A'])(
    'should handle malformed URL encoding without throwing: %s',
    (path) => {
      expect(isHtmlFilePath(path)).toBe(false);
    },
  );
});
