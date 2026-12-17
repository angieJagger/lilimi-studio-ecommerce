import { describe, expect, it } from 'vitest';
import { isStaticAssetPath } from './static-asset-path';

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
